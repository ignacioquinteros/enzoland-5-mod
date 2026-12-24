package com.example.client;

import com.example.network.PlayerActionPayload;
import com.example.network.PlayerImpactFeedbackPayload;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** Combate del lado del cliente: dash, parry, combo de ataque y lock-on. */
public final class CombatClient {

    // Rango del raycast propio de ataque (pendiente: calibrar segun el alcance real de las animaciones)
    private static final double ATTACK_RANGE = 4.0;

    // --- Velocidades del combo de ataque por arma y paso ---
    static final Map<String, Float> SWORD_SPEED = Map.of("1", 2.0f, "2", 2.0f, "3", 1.1f);
    static final Map<String, Float> AXE_SPEED = Map.of("1", 1.4f, "2", 1.4f, "3", 1.0f);

    static final Map<String, Float> SPEAR_SPEED = Map.of("1", 1.8f, "2", 1.8f, "3", 1.3f);
    static final Map<String, Float> MACE_SPEED = Map.of("1", 1.2f, "2", 1.2f, "3", 0.9f);

    static Map<String, Float> speedsFor(String weapon) {
        return switch (weapon) {
            case "sword" -> SWORD_SPEED;
            case "axe" -> AXE_SPEED;
            case "spear" -> SPEAR_SPEED;
            case "mace" -> MACE_SPEED;
            default -> null; // arco y ballesta no tienen combo
        };
    }

    // Mantener R: despues de la animacion de parry el escudo queda en alto
    private static final long SHIELD_HOLD_DELAY_MS = 550;
    private static boolean shieldHeld = false;

    private static final long DOUBLE_TAP_WINDOW_MS = 300;
    private static long lastLeftPressTime = 0;
    private static boolean wasLeftDownLastTick = false;

    private static long lastRightPressTime = 0;
    private static boolean wasRightDownLastTick = false;

    private static final long DASH_COOLDOWN_MS = 1500;
    private static long lastDashTriggerTime = 0;

    private static final KeyMapping PARRY_KEY = new KeyMapping(
            "key.enzoland5.parry",
            InputConstants.Type.KEYSYM,
            InputConstants.KEY_R,
            KeyMapping.Category.GAMEPLAY
    );

    private static final KeyMapping LOCK_ON_KEY = new KeyMapping(
            "key.enzoland5.lockon",
            InputConstants.Type.MOUSE,
            2, // boton del medio (rueda) del mouse
            KeyMapping.Category.GAMEPLAY
    );

    private static final long PARRY_COOLDOWN_MS = 800;
    private static long lastParryTriggerTime = 0;

    // --- Estado del combo de ataque ---
    private static int comboStep = 1;
    private static int lastWeaponSlot = -1;
    private static boolean attackAnimationRunning = false;
    private static long attackAnimationEndTime = 0;
    private static long attackAnimationStartTime = Long.MAX_VALUE;
    private static boolean wasAttackDownLastTick = false;
    private static boolean attackQueued = false; // click hecho mientras el golpe anterior seguia en curso

    /** true si con lo que tiene en la mano no hay que dejar pasar el golpe de Minecraft. */
    public static boolean blocksVanillaAttack(Minecraft client) {
        if (client.player == null || Enzoland5CameraState.isBuildMode()) return false;
        String weapon = Weapons.type(client.player.getMainHandItem());
        return weapon != null && speedsFor(weapon) != null;
    }
    private CombatClient() {}

    public static void register() {
        KeyBindingHelper.registerKeyBinding(PARRY_KEY);
        KeyBindingHelper.registerKeyBinding(LOCK_ON_KEY);

        ClientPlayNetworking.registerGlobalReceiver(PlayerImpactFeedbackPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> {
                if (payload.impactType().equals("parry")) {
                    Enzoland5CameraState.triggerImpactFreeze(150);
                }
            });
        });

        // --- Proyeccion del marcador de lock-on a la pantalla ---
        WorldRenderEvents.END_MAIN.register(context -> {
            if (!Enzoland5CameraState.isLockedOn()) {
                Enzoland5CameraState.setLockOnMarkerScreenPosition(0, 0, false);
                return;
            }

            LivingEntity target = Enzoland5CameraState.getLockedTarget();
            Vec3 targetPos = target.position().add(0, target.getBbHeight() * 0.5, 0);
            Vec3 camPos = context.worldState().cameraRenderState.pos;

            Vector4f clip = new Vector4f(
                    (float) (targetPos.x - camPos.x),
                    (float) (targetPos.y - camPos.y),
                    (float) (targetPos.z - camPos.z),
                    1.0f
            );

            int screenWidth = Minecraft.getInstance().getWindow().getGuiScaledWidth();
            int screenHeight = Minecraft.getInstance().getWindow().getGuiScaledHeight();
            float aspectRatio = (float) screenWidth / (float) screenHeight;
            float fovDegrees = Minecraft.getInstance().options.fov().get();

            Matrix4f projectionMatrix = new Matrix4f().perspective(
                    (float) Math.toRadians(fovDegrees),
                    aspectRatio,
                    0.05f,
                    1000f
            );

            Matrix4f combined = new Matrix4f(projectionMatrix).mul(RenderSystem.getModelViewMatrix());
            clip.mul(combined);

            if (clip.w() <= 0.0f) {
                Enzoland5CameraState.setLockOnMarkerScreenPosition(0, 0, false);
                return;
            }

            float ndcX = clip.x() / clip.w();
            float ndcY = clip.y() / clip.w();

            double screenX = (ndcX * 0.5 + 0.5) * screenWidth;
            double screenY = (1.0 - (ndcY * 0.5 + 0.5)) * screenHeight;

            Enzoland5CameraState.setLockOnMarkerScreenPosition(screenX, screenY, true);
        });

        // --- Registrado UNA SOLA VEZ (antes estaba adentro del tick por error) ---
        HudRenderCallback.EVENT.register((drawContext, deltaTracker) -> {
            if (!Enzoland5CameraState.isLockOnMarkerVisible()) {
                return;
            }
            int x = (int) Enzoland5CameraState.getLockOnMarkerScreenX();
            int y = (int) Enzoland5CameraState.getLockOnMarkerScreenY();
            int size = 1;
            drawContext.fill(x - size, y - size, x + size, y + size, 0xFFFFFFFF);
        });
    }

    /** Lo llama el tick principal, con el jugador ya cargado. */
    static void tick(UUID localUuid, boolean inDialogue) {
        boolean isLeftDownNow = Minecraft.getInstance().options.keyLeft.isDown();
        boolean isRightDownNow = Minecraft.getInstance().options.keyRight.isDown();
        boolean isOnGround = Minecraft.getInstance().player.onGround();
        boolean isCrouching = Minecraft.getInstance().player.isCrouching();

        // --- Doble-A: dash izquierda (se permite agachado) ---
        if (isLeftDownNow && !wasLeftDownLastTick) {
            long now = System.currentTimeMillis();
            if (now - lastLeftPressTime <= DOUBLE_TAP_WINDOW_MS && isOnGround && !inDialogue) {
                if (tryStartDashCooldown(now)) {
                    lowerShield(localUuid);
                    ActionAnimations.play(localUuid, "dash_left", false, ActionAnimations.DEFAULT_SPEED, false);
                    ClientPlayNetworking.send(new PlayerActionPayload("dash_left", ""));
                }
            }
            lastLeftPressTime = now;
        }
        wasLeftDownLastTick = isLeftDownNow;

        // --- Doble-D: dash derecha (animacion propia; se permite agachado) ---
        if (isRightDownNow && !wasRightDownLastTick) {
            long now = System.currentTimeMillis();
            if (now - lastRightPressTime <= DOUBLE_TAP_WINDOW_MS && isOnGround && !inDialogue) {
                if (tryStartDashCooldown(now)) {
                    lowerShield(localUuid);
                    ActionAnimations.play(localUuid, "dash_right", false, ActionAnimations.DEFAULT_SPEED, false);
                    ClientPlayNetworking.send(new PlayerActionPayload("dash_right", ""));
                }
            }
            lastRightPressTime = now;
        }
        wasRightDownLastTick = isRightDownNow;

        // --- Parry: tecla R (no se puede agachado) ---
        while (PARRY_KEY.consumeClick()) {
            if (!isOnGround || isCrouching || inDialogue) {
                System.out.println("[DEBUG] Parry ignorado: en el aire o agachado");
                continue;
            }

            long now = System.currentTimeMillis();
            long timeSinceLastParry = now - lastParryTriggerTime;

            if (timeSinceLastParry < PARRY_COOLDOWN_MS) {
                System.out.println("[DEBUG] Parry en cooldown, ignorado");
            } else {
                lastParryTriggerTime = now;
                ActionAnimations.play(localUuid, "parry", false, ActionAnimations.DEFAULT_SPEED, false);
                ClientPlayNetworking.send(new PlayerActionPayload("parry", ""));
            }
        }

        // --- Escudo en alto mientras se siga apretando R ---
        boolean canShield = PARRY_KEY.isDown() && isOnGround && !isCrouching && !inDialogue
                && !Minecraft.getInstance().player.isUsingItem();
        if (!canShield) {
            lowerShield(localUuid);
        } else if (!shieldHeld && lastParryTriggerTime > lastDashTriggerTime
                && System.currentTimeMillis() - lastParryTriggerTime >= SHIELD_HOLD_DELAY_MS) {
            shieldHeld = true;
            ActionAnimations.loop(localUuid, "shield_hold");
            ClientPlayNetworking.send(new PlayerActionPayload("shield_up", ""));
        }

        // --- Combo de ataque (click izquierdo, no se puede agachado) ---
        int currentSlot = Minecraft.getInstance().player.getInventory().getSelectedSlot();
        long now = System.currentTimeMillis();
        // Cambiar de arma, esquivar o hacer parry corta el combo
        boolean interrupted = lastDashTriggerTime >= attackAnimationStartTime
                || lastParryTriggerTime >= attackAnimationStartTime;
        if (currentSlot != lastWeaponSlot || interrupted) {
            comboStep = 1;
            attackAnimationRunning = false;
            attackQueued = false;
            attackAnimationStartTime = Long.MAX_VALUE;
            attackAnimationEndTime = 0;
            lastWeaponSlot = currentSlot;
        }

        if (attackAnimationRunning && now >= attackAnimationEndTime) {
            attackAnimationRunning = false;
            comboStep = comboStep >= 3 ? 1 : comboStep + 1;
        }
        // Se paso la ventana: el proximo golpe vuelve a ser el primero
        if (!attackAnimationRunning && now > attackAnimationEndTime + ActionAnimations.COMBO_WINDOW_MS) {
            comboStep = 1;
        }

        boolean isAttackDownNow = Minecraft.getInstance().options.keyAttack.isDown();
        if (isAttackDownNow && !wasAttackDownLastTick) {
            attackQueued = true;
        }
        if (attackQueued && !attackAnimationRunning) {
            attackQueued = false;
            String weapon = Weapons.type(Minecraft.getInstance().player.getMainHandItem());
            if (weapon != null && speedsFor(weapon) != null && !shieldHeld && isOnGround && !isCrouching && !inDialogue) {
                Map<String, Float> speedMap = speedsFor(weapon);
                float speed = speedMap.get(String.valueOf(comboStep));
                String animationName = "attack_" + weapon + "_" + comboStep;

                attackAnimationRunning = true;
                attackAnimationStartTime = now;
                attackAnimationEndTime = now + (long) (1000 / speed);

                List<LivingEntity> hitTargets = findAttackTargets(ATTACK_RANGE);
                String hitTargetUuids = hitTargets.isEmpty()
                        ? ""
                        : hitTargets.stream().map(entity -> entity.getUUID().toString()).collect(Collectors.joining(","));

                ActionAnimations.play(localUuid, animationName, false, speed, false);
                ClientPlayNetworking.send(new PlayerActionPayload(animationName, hitTargetUuids));
            }
        }
        wasAttackDownLastTick = isAttackDownNow;

        // --- Lock-on: toggle y limpieza de objetivo invalido ---
        while (LOCK_ON_KEY.consumeClick()) {
            toggleLockOn();
        }

        LivingEntity currentTarget = Enzoland5CameraState.getLockedTarget();
        if (currentTarget != null) {
            double distanceSq = Minecraft.getInstance().player.distanceToSqr(currentTarget);
            if (!currentTarget.isAlive() || distanceSq > LOCK_ON_RANGE * LOCK_ON_RANGE) {
                Enzoland5CameraState.clearLockedTarget();
            }
        }
    }

    private static void lowerShield(UUID localUuid) {
        if (!shieldHeld) return;
        shieldHeld = false;
        ActionAnimations.loop(localUuid, "stop");
        ClientPlayNetworking.send(new PlayerActionPayload("shield_down", ""));
    }

    private static boolean tryStartDashCooldown(long now) {
        if (now - lastDashTriggerTime < DASH_COOLDOWN_MS) {
            System.out.println("[DEBUG] Dash en cooldown, ignorado");
            return false;
        }
        lastDashTriggerTime = now;
        return true;
    }

    private static final double LOCK_ON_RANGE = 15.0;
    private static final double LOCK_ON_MAX_ANGLE_DEGREES = 60.0;

    private static void toggleLockOn() {
        if (Enzoland5CameraState.isLockedOn()) {
            Enzoland5CameraState.clearLockedTarget();
            return;
        }
        LivingEntity target = findLockOnTarget();
        if (target != null) {
            Enzoland5CameraState.setLockedTarget(target);
        }
    }

    private static LivingEntity findLockOnTarget() {
        if (Minecraft.getInstance().player == null || Minecraft.getInstance().level == null) {
            return null;
        }

        double cameraYawRad = Math.toRadians(Enzoland5CameraState.getCameraYaw());
        double forwardX = -Math.sin(cameraYawRad);
        double forwardZ = Math.cos(cameraYawRad);

        double playerX = Minecraft.getInstance().player.getX();
        double playerZ = Minecraft.getInstance().player.getZ();

        List<LivingEntity> candidates = Minecraft.getInstance().level.getEntitiesOfClass(
                LivingEntity.class,
                Minecraft.getInstance().player.getBoundingBox().inflate(LOCK_ON_RANGE)
        );

        LivingEntity best = null;
        double bestAngle = LOCK_ON_MAX_ANGLE_DEGREES;

        for (LivingEntity candidate : candidates) {
            if (!(candidate instanceof Enemy) || !candidate.isAlive()) {
                continue;
            }

            double dx = candidate.getX() - playerX;
            double dz = candidate.getZ() - playerZ;
            double distance = Math.sqrt(dx * dx + dz * dz);
            if (distance < 0.001) {
                continue;
            }

            double dirX = dx / distance;
            double dirZ = dz / distance;
            double dot = forwardX * dirX + forwardZ * dirZ;
            double angle = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, dot))));

            if (angle < bestAngle) {
                bestAngle = angle;
                best = candidate;
            }
        }

        return best;
    }

    private static final double ATTACK_MAX_ANGLE_DEGREES = 50.0;

    private static List<LivingEntity> findAttackTargets(double range) {
        List<LivingEntity> hits = new ArrayList<>();
        if (Minecraft.getInstance().player == null || Minecraft.getInstance().level == null) {
            return hits;
        }

        double cameraYawRad = Math.toRadians(Enzoland5CameraState.getCameraYaw());
        double forwardX = -Math.sin(cameraYawRad);
        double forwardZ = Math.cos(cameraYawRad);

        double playerX = Minecraft.getInstance().player.getX();
        double playerZ = Minecraft.getInstance().player.getZ();

        List<LivingEntity> candidates = Minecraft.getInstance().level.getEntitiesOfClass(
                LivingEntity.class,
                Minecraft.getInstance().player.getBoundingBox().inflate(range)
        );

        for (LivingEntity candidate : candidates) {
            if (candidate == Minecraft.getInstance().player || !candidate.isAlive()) {
                continue;
            }

            double dx = candidate.getX() - playerX;
            double dz = candidate.getZ() - playerZ;
            double distance = Math.sqrt(dx * dx + dz * dz);
            if (distance < 0.001 || distance > range) {
                continue;
            }

            double dirX = dx / distance;
            double dirZ = dz / distance;
            double dot = forwardX * dirX + forwardZ * dirZ;
            double angle = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, dot))));

            if (angle < ATTACK_MAX_ANGLE_DEGREES) {
                hits.add(candidate);
            }
        }

        return hits;
    }
}