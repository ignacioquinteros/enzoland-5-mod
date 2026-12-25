package com.example.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

public class Enzoland5CameraState {

    private static double cameraYaw;
    private static double cameraPitch;
    private static boolean buildCameraMode = false;

    private static final double CAMERA_SENSITIVITY_MULTIPLIER = 0.1;

    private static final float SHOULDER_OFFSET = 0.6f; // placeholder, a calibrar si queda invertido cambiar el signo

    private static float movementZoom = 0f;
    private static final float MAX_MOVEMENT_ZOOM = 0.3f; // placeholder, cuanto se "acerca" al moverse
    private static final float MOVEMENT_ZOOM_LERP_SPEED = 0.05f; // que tan rapido llega al maximo
    private static final float RIDING_ZOOM = 0.7f; // zoom al ir en carreta


    private static long cameraFreezeUntilMs = 0;
    private static double frozenYaw;
    private static double frozenPitch;
    private static double frozenX;
    private static double frozenY;
    private static double frozenZ;

    private static final double SHAKE_YAW_AMPLITUDE_1 = 0.06;
    private static final double SHAKE_YAW_AMPLITUDE_2 = 0.03;
    private static final double SHAKE_PITCH_AMPLITUDE_1 = 0.05;
    private static final double SHAKE_PITCH_AMPLITUDE_2 = 0.025;

    public static double getShakeYawOffset() {
        double t = System.currentTimeMillis() / 1000.0;
        return Math.sin(t * 1.7) * SHAKE_YAW_AMPLITUDE_1
                + Math.sin(t * 4.3 + 1.0) * SHAKE_YAW_AMPLITUDE_2;
    }

    public static double getShakePitchOffset() {
        double t = System.currentTimeMillis() / 1000.0;
        return Math.sin(t * 2.3 + 0.5) * SHAKE_PITCH_AMPLITUDE_1
                + Math.sin(t * 5.1 + 2.0) * SHAKE_PITCH_AMPLITUDE_2;
    }

    public static void addRotation(double yawDelta, double pitchDelta) {
        cameraYaw += yawDelta * CAMERA_SENSITIVITY_MULTIPLIER;
        cameraPitch = clampPitch(cameraPitch + pitchDelta * CAMERA_SENSITIVITY_MULTIPLIER);
    }

    private static double clampPitch(double pitch) {
        return Math.max(-90.0, Math.min(90.0, pitch));
    }

    public static double getCameraYaw() {
        return cameraYaw;
    }

    public static double getCameraPitch() {
        return cameraPitch;
    }

    public static boolean isBuildMode() {
        return buildCameraMode;
    }

    public static void toggleBuildMode() {
        buildCameraMode = !buildCameraMode;
    }

    public static float getShoulderOffset() {
        return SHOULDER_OFFSET;
    }

    public static void updateMovementZoom(boolean isMoving, boolean isRiding) {
        float target = isRiding ? RIDING_ZOOM : isMoving ? MAX_MOVEMENT_ZOOM : 0f;
        movementZoom += (target - movementZoom) * MOVEMENT_ZOOM_LERP_SPEED;
    }

    public static float getMovementZoom() {
        return movementZoom;
    }

    public static void triggerImpactFreeze(long durationMs) {
        cameraFreezeUntilMs = System.currentTimeMillis() + durationMs;
        frozenYaw = cameraYaw;
        frozenPitch = cameraPitch;

        Vec3 currentPos = Minecraft.getInstance().gameRenderer.getMainCamera().position();
        frozenX = currentPos.x;
        frozenY = currentPos.y;
        frozenZ = currentPos.z;
    }

    public static boolean isCameraFrozen() {
        return System.currentTimeMillis() < cameraFreezeUntilMs;
    }

    public static double getFrozenYaw() {
        return frozenYaw;
    }

    public static double getFrozenPitch() {
        return frozenPitch;
    }

    public static double getFrozenX() {
        return frozenX;
    }

    public static double getFrozenY() {
        return frozenY;
    }

    public static double getFrozenZ() {
        return frozenZ;
    }

    private static LivingEntity lockedTarget = null;
    private static final float LOCK_ON_TRACK_SPEED = 10f; // grados por tick, velocidad de seguimiento

    public static boolean isLockedOn() {
        return lockedTarget != null && lockedTarget.isAlive();
    }

    public static LivingEntity getLockedTarget() {
        return lockedTarget;
    }

    public static void setLockedTarget(LivingEntity target) {
        lockedTarget = target;
    }

    public static void clearLockedTarget() {
        lockedTarget = null;
    }

    public static void updateLockOnTracking(Vec3 cameraPosition) {
        if (!isLockedOn()) {
            return;
        }
        Vec3 targetPos = lockedTarget.getEyePosition();
        double dx = targetPos.x - cameraPosition.x;
        double dy = targetPos.y - cameraPosition.y;
        double dz = targetPos.z - cameraPosition.z;
        double horizontalDistance = Math.sqrt(dx * dx + dz * dz);

        double desiredYaw = Math.toDegrees(Math.atan2(dz, dx)) - 90.0;
        double desiredPitch = -Math.toDegrees(Math.atan2(dy, horizontalDistance));

        cameraYaw = approachAngle(cameraYaw, desiredYaw, LOCK_ON_TRACK_SPEED);
        cameraPitch = clampPitch(approachAngle(cameraPitch, desiredPitch, LOCK_ON_TRACK_SPEED));
    }

    private static double approachAngle(double current, double target, double maxDelta) {
        double diff = ((target - current + 180) % 360 + 360) % 360 - 180;
        double clamped = Math.max(-maxDelta, Math.min(maxDelta, diff));
        return current + clamped;
    }

    private static double lockOnMarkerScreenX;
    private static double lockOnMarkerScreenY;
    private static boolean lockOnMarkerVisible = false;

    public static void setLockOnMarkerScreenPosition(double x, double y, boolean visible) {
        lockOnMarkerScreenX = x;
        lockOnMarkerScreenY = y;
        lockOnMarkerVisible = visible;
    }

    public static double getLockOnMarkerScreenX() {
        return lockOnMarkerScreenX;
    }

    public static double getLockOnMarkerScreenY() {
        return lockOnMarkerScreenY;
    }

    public static boolean isLockOnMarkerVisible() {
        return lockOnMarkerVisible;
    }
}