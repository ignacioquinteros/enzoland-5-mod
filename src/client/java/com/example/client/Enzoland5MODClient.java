package com.example.client;

import com.example.network.*;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.zigythebird.playeranim.animation.PlayerAnimationController;
import com.zigythebird.playeranim.animation.PlayerRawAnimationBuilder;
import com.zigythebird.playeranim.api.PlayerAnimationFactory;
import com.zigythebird.playeranimcore.animation.*;
import com.zigythebird.playeranimcore.animation.layered.modifier.AbstractFadeModifier;
import com.zigythebird.playeranimcore.animation.layered.modifier.MirrorModifier;
import com.zigythebird.playeranimcore.animation.layered.modifier.SpeedModifier;
import com.zigythebird.playeranimcore.easing.EasingType;
import com.zigythebird.playeranimcore.enums.FadeType;
import com.zigythebird.playeranimcore.enums.PlayState;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.*;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.minecraft.client.CameraType;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.MutableComponent;
import com.example.network.PlayerImpactFeedbackPayload;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;

import java.util.stream.Collectors;
import com.example.client.gui.BestiaryScreen;
import com.example.client.gui.BestiaryData;
import com.example.client.gui.CodexScreen;
import com.example.client.gui.CodexCategory;
import com.example.client.gui.CodexData;
import com.example.client.PickupClientState;
import com.example.network.PickupSyncPayload;
import com.example.network.PickupCollectedPayload;
import com.example.network.PickupCompletePayload;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.world.entity.player.PlayerSkin;
import com.example.network.ZoneDiscoveredPayload;
import com.example.client.gui.CodexCategory;
import com.example.client.gui.CodexData;
import com.example.network.ZoneEnteredPayload;
import com.example.client.MapClientState;
import com.example.client.gui.MapScreen;
import com.example.network.PlayerPositionsPayload;
import com.example.network.ZoneListPayload;
import com.example.network.ZoneTerrainPayload;
import com.example.client.ZoneTerrainClient;
import com.example.client.PortalClientState;
import com.example.network.PortalListPayload;
import com.example.network.PortalTravelPayload;

// Las 3 clases de PAL que ya resolviste antes (PlayerAnimationFactory,
// PlayerAnimationController, PlayerRawAnimationBuilder) deberían seguir
// importadas de la vez pasada. Si no, Alt+Enter de nuevo sobre ellas.

public class Enzoland5MODClient implements ClientModInitializer {

    public static final Identifier ANIMATION_LAYER_ID =
            Identifier.fromNamespaceAndPath("enzoland-5-mod", "movement_layer");

    public static final Identifier ACTION_LAYER_ID =
            Identifier.fromNamespaceAndPath("enzoland-5-mod", "action_layer");

    public static AnimationController movementController(UUID uuid) {
        return movementControllers.get(uuid);
    }

    private static final float MOVEMENT_THRESHOLD = 0.01f;

    // Velocidad de giro del cuerpo hacia la camara al moverse (grados por tick)
    private static final float BODY_ROTATION_SPEED_DEGREES_PER_TICK = 9f;

    // Rango del raycast propio de ataque (pendiente: calibrar segun el alcance real de las animaciones)
    private static final double ATTACK_RANGE = 4.0;

    private static final Map<String, Double> WALK_DIRECTION_ANGLES = new LinkedHashMap<>();
    static {
        WALK_DIRECTION_ANGLES.put("walk", 0.0);
        WALK_DIRECTION_ANGLES.put("walk_right", 90.0);
        WALK_DIRECTION_ANGLES.put("walk_back_right", 135.0);
        WALK_DIRECTION_ANGLES.put("walk_back", 180.0);
        WALK_DIRECTION_ANGLES.put("walk_back_left", -135.0);
        WALK_DIRECTION_ANGLES.put("walk_left", -90.0);
    }

    private static final Map<String, Double> RUN_DIRECTION_ANGLES = new LinkedHashMap<>();
    static {
        RUN_DIRECTION_ANGLES.put("run", 0.0);
        RUN_DIRECTION_ANGLES.put("run_right", 90.0);
        RUN_DIRECTION_ANGLES.put("run_left", -90.0);
    }

    private static final Map<String, Double> SHIFT_WALK_DIRECTION_ANGLES = new LinkedHashMap<>();
    static {
        SHIFT_WALK_DIRECTION_ANGLES.put("shift_walk", 0.0);
        SHIFT_WALK_DIRECTION_ANGLES.put("shift_walk_right", 90.0);
        SHIFT_WALK_DIRECTION_ANGLES.put("shift_walk_back_right", 135.0);
        SHIFT_WALK_DIRECTION_ANGLES.put("shift_walk_back", 180.0);
        SHIFT_WALK_DIRECTION_ANGLES.put("shift_walk_back_left", -135.0);
        SHIFT_WALK_DIRECTION_ANGLES.put("shift_walk_left", -90.0);
    }

    // --- Velocidades del combo de ataque por arma y paso ---
    private static final Map<String, Float> SWORD_SPEED = Map.of("1", 2.0f, "2", 2.0f, "3", 1.4f);
    private static final Map<String, Float> AXE_SPEED = Map.of("1", 1.4f, "2", 1.4f, "3", 1.0f);
    private static final float DEFAULT_ACTION_SPEED = 1.6f; // dash/parry

    private static final Map<String, RawAnimation> animationCache = new LinkedHashMap<>();

    private static RawAnimation getAnimation(String name) {
        return animationCache.computeIfAbsent(name, n ->
                PlayerRawAnimationBuilder.begin()
                        .then(Identifier.fromNamespaceAndPath("enzoland-5-mod", n), Animation.LoopType.LOOP)
                        .build()
        );
    }

    private static RawAnimation buildActionAnimation(String name) {
        return PlayerRawAnimationBuilder.begin()
                .then(Identifier.fromNamespaceAndPath("enzoland-5-mod", name), Animation.LoopType.PLAY_ONCE)
                .build();
    }

    private static RawAnimation buildLoopActionAnimation(String name) {
        return PlayerRawAnimationBuilder.begin()
                .then(Identifier.fromNamespaceAndPath("enzoland-5-mod", name), Animation.LoopType.LOOP)
                .build();
    }

    private static double angleDifference(double a, double b) {
        double diff = (a - b + 180) % 360 - 180;
        return diff < -180 ? diff + 360 : diff;
    }

    private static float rotateTowards(float current, float target, float maxDeltaPerTick) {
        double diff = angleDifference(target, current);
        double clamped = Math.max(-maxDeltaPerTick, Math.min(maxDeltaPerTick, diff));
        return (float) (current + clamped);
    }

    private static String closestDirection(double movementAngle, Map<String, Double> directionMap) {
        String best = null;
        double bestDiff = Double.MAX_VALUE;
        for (Map.Entry<String, Double> entry : directionMap.entrySet()) {
            double diff = Math.abs(angleDifference(movementAngle, entry.getValue()));
            if (diff < bestDiff) {
                bestDiff = diff;
                best = entry.getKey();
            }
        }
        return best;
    }

    private static double computeMovementAngle(Avatar player) {
        double dx = player.getDeltaMovement().x;
        double dz = player.getDeltaMovement().z;

        float yawRad = (float) Math.toRadians(player.getYRot());
        double forwardX = -Math.sin(yawRad);
        double forwardZ = Math.cos(yawRad);
        double rightX = Math.cos(yawRad);
        double rightZ = Math.sin(yawRad);

        double localForward = dx * forwardX + dz * forwardZ;
        double localRight = dx * rightX + dz * rightZ;

        return Math.toDegrees(Math.atan2(localRight, localForward));
    }

    private static class ActionState {
        AnimationController controller;
        MirrorModifier mirrorModifier;
        SpeedModifier speedModifier;
    }

    private static final java.util.Set<UUID> bookOpenPlayers = new java.util.HashSet<>();

    public static boolean isBookOpen(UUID id) {
        return bookOpenPlayers.contains(id);
    }

    private static final Map<UUID, ActionState> actionStates = new LinkedHashMap<>();

    private static final Map<UUID, AnimationController> movementControllers = new LinkedHashMap<>();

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

    private static final KeyMapping BESTIARY_KEY = new KeyMapping(
            "key.enzoland5.bestiary",
            InputConstants.Type.KEYSYM,
            InputConstants.KEY_B,
            KeyMapping.Category.GAMEPLAY
    );

    private static final KeyMapping CODEX_KEY = new KeyMapping(
            "key.enzoland5.codex",
            InputConstants.Type.KEYSYM,
            InputConstants.KEY_C,
            KeyMapping.Category.GAMEPLAY
    );

    private static final KeyMapping PICKUP_KEY = new KeyMapping(
            "key.enzoland5.pickup",
            InputConstants.Type.KEYSYM,
            InputConstants.KEY_F,
            KeyMapping.Category.GAMEPLAY
    );

    private static final KeyMapping MAP_KEY = new KeyMapping(
            "key.enzoland5.map",
            InputConstants.Type.KEYSYM,
            InputConstants.KEY_M,
            KeyMapping.Category.GAMEPLAY
    );

    private static final double PICKUP_RANGE = 3.5;
    private static final double PORTAL_USE_RADIUS = 2.0;
    private static final int PICKUP_HOLD_TICKS = 40; // 2 segundos

    private static PickupClientState.Instance nearbyPickup = null;
    private static int pickupHoldTicks = 0;
    private static double pickupPromptScreenX = 0, pickupPromptScreenY = 0;
    private static boolean pickupPromptVisible = false;

    private static PortalClientState.Portal nearbyPortal = null;
    private static double portalPromptScreenX = 0, portalPromptScreenY = 0;
    private static boolean portalPromptVisible = false;

    // --- NPCs interactuables (prompt de F) ---
    private static Avatar nearbyNpc = null;
    private static double npcPromptScreenX = 0, npcPromptScreenY = 0;
    private static boolean npcPromptVisible = false;
    private static final double NPC_INTERACT_RADIUS = 2.5;

    // Idle propio por tipo de NPC. Se completa cuando exista la animacion en Blockbench, por ejemplo:
    // NPC_IDLE_BY_TYPE.put("herrero", "herrero_idle");
    private static final Map<String, String> NPC_IDLE_BY_TYPE = new HashMap<>();

    // --- Aviso al servidor de que ya estamos dentro del mundo (para que mande zonas, terreno, pickups, portales, NPCs) ---
    private static boolean readySignalSent = false;
    private static int readyWaitTicks = 0;

    private static final long PARRY_COOLDOWN_MS = 800;
    private static long lastParryTriggerTime = 0;

    // --- Estado del combo de ataque ---
    private static int comboStep = 1;
    private static int lastWeaponSlot = -1;
    private static boolean attackAnimationRunning = false;
    private static long attackAnimationEndTime = 0;
    private static boolean wasAttackDownLastTick = false;
    private static float lockedBodyYaw = 0f;
    private static boolean lockedBodyYawInitialized = false;

    private static String weaponNameForSlot(int slot) {
        return switch (slot) {
            case 0 -> "sword";
            case 1 -> "axe";
            default -> null; // slot 2 (arco) no tiene combo por ahora
        };
    }

    private static String resolveZoneName(String zoneId) {
        return CodexData.entries(CodexCategory.ZONAS).stream()
                .filter(e -> e.id().equals(zoneId))
                .findFirst()
                .map(CodexData.Entry::name)
                .orElse(zoneId);
    }

    private static float speedForAction(String action) {
        if (action.startsWith("npc_")) {
            return 1.0f; // gestos de NPCs: a velocidad normal
        }
        if (action.startsWith("attack_sword_")) {
            return SWORD_SPEED.get(action.substring("attack_sword_".length()));
        }
        if (action.startsWith("attack_axe_")) {
            return AXE_SPEED.get(action.substring("attack_axe_".length()));
        }
        return DEFAULT_ACTION_SPEED; // dash_left, dash_right, parry
    }


    @Override
    public void onInitializeClient() {
        KeyBindingHelper.registerKeyBinding(PARRY_KEY);
        KeyBindingHelper.registerKeyBinding(LOCK_ON_KEY);
        KeyBindingHelper.registerKeyBinding(BESTIARY_KEY);
        KeyBindingHelper.registerKeyBinding(CODEX_KEY);
        KeyBindingHelper.registerKeyBinding(PICKUP_KEY);
        KeyBindingHelper.registerKeyBinding(MAP_KEY);

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(ClientCommandManager.literal("camaraconstruccion")
                    .executes(context -> {
                        Enzoland5CameraState.toggleBuildMode();
                        boolean nowInBuildMode = Enzoland5CameraState.isBuildMode();

                        MutableComponent mensaje = nowInBuildMode
                                ? Component.literal("⚒ ")
                                .append(Component.literal("Modo construccion").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
                                .append(Component.literal(" activado").withStyle(ChatFormatting.GOLD))
                                .append(Component.literal(" - camara libre para construir").withStyle(ChatFormatting.GRAY))
                                : Component.literal("🎥 ")
                                .append(Component.literal("Modo construccion").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD))
                                .append(Component.literal(" desactivado").withStyle(ChatFormatting.AQUA))
                                .append(Component.literal(" - camara de combate fija").withStyle(ChatFormatting.GRAY));

                        Minecraft.getInstance().player.displayClientMessage(mensaje, false);
                        return 1;
                    }));

            dispatcher.register(ClientCommandManager.literal("cine")
                    .then(ClientCommandManager.literal("play")
                            .then(ClientCommandManager.argument("id", StringArgumentType.word())
                                    .executes(context -> {
                                        CinematicPlayer.start(StringArgumentType.getString(context, "id"));
                                        return 1;
                                    })))
                    .then(ClientCommandManager.literal("edit")
                            .then(ClientCommandManager.argument("id", StringArgumentType.word())
                                    .executes(context -> {
                                        CinematicPlayer.startEditor(StringArgumentType.getString(context, "id"));
                                        return 1;
                                    })))
                    .then(ClientCommandManager.literal("new")
                            .then(ClientCommandManager.argument("id", StringArgumentType.word())
                                    .executes(context -> {
                                        CinematicPlayer.createNew(StringArgumentType.getString(context, "id"));
                                        return 1;
                                    })))
                    .then(ClientCommandManager.literal("stop")
                            .executes(context -> {
                                CinematicPlayer.stop();
                                return 1;
                            }))
                    .then(ClientCommandManager.literal("list")
                            .executes(context -> {
                                context.getSource().sendFeedback(Component.literal("[cine] " + CinematicPlayer.listIds()));
                                return 1;
                            })));
        });

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            readySignalSent = false;
            readyWaitTicks = 0;
            ClientPlayNetworking.send(new TestPayload("Hola desde el mod de Enzoland 5!"));
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            bookOpenPlayers.clear();
            readySignalSent = false;
            readyWaitTicks = 0;
            NpcClientState.clear();
            DialogueHud.reset();
        });

        com.example.client.rey.ReyClient.register();
        ClientPlayNetworking.registerGlobalReceiver(PlayerActionBroadcastPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> {
                try {
                    UUID targetUuid = UUID.fromString(payload.playerUuid());
                    String action = payload.action();
                    if (action.startsWith("rey:")) {
                        com.example.client.rey.ReyClient.setPose(targetUuid, action.substring(4));
                        return;
                    }
                    if (action.equals("book_open") || action.equals("book_close")) {
                        setBookStand(targetUuid, action.equals("book_open"));
                        return;
                    }
                    boolean mirrored = action.equals("dash_right");
                    String animationToPlay = ("dash_left".equals(action) || mirrored) ? "dash_left" : action;
                    float speed = speedForAction(action);
                    triggerActionAnimation(targetUuid, animationToPlay, mirrored, speed);
                } catch (IllegalArgumentException e) {
                    System.out.println("[DEBUG] UUID invalido en el broadcast: " + payload.playerUuid());
                }
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(PlayerImpactFeedbackPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> {
                if (payload.impactType().equals("parry")) {
                    Enzoland5CameraState.triggerImpactFreeze(150);
                }
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(BestiaryUnlockPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> {
                List<String> ids = splitIds(payload.ids());

                if (payload.mode().equals("sync")) {
                    BestiaryData.setUnlocked(ids, splitIds(payload.newIds()));
                } else if (payload.mode().equals("add")) {
                    ids.forEach(BestiaryData::unlock);
                }
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(CodexUnlockPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> {
                CodexCategory category;
                try {
                    category = CodexCategory.valueOf(payload.category());
                } catch (IllegalArgumentException e) {
                    return;
                }
                List<String> ids = splitIds(payload.ids());
                if (payload.mode().equals("sync")) {
                    CodexData.setUnlocked(category, ids, splitIds(payload.newIds()));
                } else if (payload.mode().equals("add")) {
                    ids.forEach(id -> CodexData.unlock(category, id));
                }
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(PickupSyncPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> PickupClientState.applySync(payload.data()));
        });

        ClientPlayNetworking.registerGlobalReceiver(PickupCollectedPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> PickupClientState.applyCollected(payload.instanceId(), payload.playerUuid()));
        });

        ClientPlayNetworking.registerGlobalReceiver(ZoneDiscoveredPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> ZoneBannerHud.showDiscovery("Zona descubierta", resolveZoneName(payload.zoneId())));
        });

        ClientPlayNetworking.registerGlobalReceiver(ZoneEnteredPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> ZoneBannerHud.showEnter(resolveZoneName(payload.zoneId())));
        });

        ClientPlayNetworking.registerGlobalReceiver(PlayerPositionsPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> MapClientState.applyPositions(payload.data()));
        });

        ClientPlayNetworking.registerGlobalReceiver(ZoneListPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> MapClientState.applyZones(payload.data()));
        });

        ClientPlayNetworking.registerGlobalReceiver(ZoneTerrainPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> ZoneTerrainClient.apply(payload.zoneId(), payload.size(), payload.base64Data()));
        });

        ClientPlayNetworking.registerGlobalReceiver(PortalListPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> PortalClientState.apply(payload.data()));
        });

        ClientPlayNetworking.registerGlobalReceiver(NpcListPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> NpcClientState.apply(payload.data()));
        });

        ClientPlayNetworking.registerGlobalReceiver(DialogueLinePayload.TYPE, (payload, context) -> {
            context.client().execute(() -> DialogueHud.show(payload.speaker(), payload.text(), payload.durationTicks()));
        });

        ClientPlayNetworking.registerGlobalReceiver(CinematicDataPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> CinematicCache.addChunk(payload.id(), payload.index(), payload.total(), payload.chunk()));
        });

        ClientPlayNetworking.registerGlobalReceiver(CinematicControlPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> {
                if (payload.action().equals("play")) {
                    CinematicPlayer.scheduleStart(payload.id(), payload.delayTicks(), payload.viewers());
                } else if (payload.action().equals("stop")) {
                    CinematicPlayer.stop();
                }
            });
        });

        // --- Capa de movimiento: metodo simple, sin mezcla, corte seco ---
        PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(
                ANIMATION_LAYER_ID,
                5,
                player -> new PlayerAnimationController(player,
                        (controller, state, animSetter) -> {
                            movementControllers.put(player.getUUID(), controller);
                            if (player.getPose() == Pose.SWIMMING) {
                                return PlayState.STOP;
                            }

                            boolean isMoving = player.walkAnimation.speed() > MOVEMENT_THRESHOLD;

                            if (player.isCrouching()) {
                                if (!isMoving) {
                                    return animSetter.setAnimation(getAnimation("shift"));
                                }
                                double shiftAngle = computeMovementAngle(player);
                                String shiftDirection = closestDirection(shiftAngle, SHIFT_WALK_DIRECTION_ANGLES);
                                return animSetter.setAnimation(getAnimation(shiftDirection));
                            }

                            if (!isMoving) {
                                return animSetter.setAnimation(getAnimation(idleAnimationFor(player)));
                            }

                            double angle = computeMovementAngle(player);
                            Map<String, Double> directionMap = player.isSprinting()
                                    ? RUN_DIRECTION_ANGLES
                                    : WALK_DIRECTION_ANGLES;
                            String direction = closestDirection(angle, directionMap);
                            return animSetter.setAnimation(getAnimation(direction));
                        }
                )
        );

        // --- Registrado UNA SOLA VEZ (antes estaba adentro del tick por error) ---
        WorldRenderEvents.END_MAIN.register(context -> {
            if (!Enzoland5CameraState.isBuildMode()) {
                Minecraft.getInstance().player.setYRot((float) Enzoland5CameraState.getCameraYaw());
                Minecraft.getInstance().player.setXRot((float) Enzoland5CameraState.getCameraPitch());
            }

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

        WorldRenderEvents.END_MAIN.register(context -> {
            PickupClientState.Instance inst = getNearbyPickup();
            if (inst == null) {
                pickupPromptVisible = false;
            } else {
                Vec3 camPos = context.worldState().cameraRenderState.pos;
                double wx = inst.x, wy = inst.y + 0.9, wz = inst.z; // un poco arriba del punto de anclaje
                Vector4f clip = new Vector4f(
                        (float) (wx - camPos.x),
                        (float) (wy - camPos.y),
                        (float) (wz - camPos.z),
                        1.0f
                );

                int screenWidth = Minecraft.getInstance().getWindow().getGuiScaledWidth();
                int screenHeight = Minecraft.getInstance().getWindow().getGuiScaledHeight();
                float aspectRatio = (float) screenWidth / (float) screenHeight;
                float fovDegrees = Minecraft.getInstance().options.fov().get();

                Matrix4f projectionMatrix = new Matrix4f().perspective(
                        (float) Math.toRadians(fovDegrees), aspectRatio, 0.05f, 1000f);
                Matrix4f combined = new Matrix4f(projectionMatrix).mul(RenderSystem.getModelViewMatrix());
                clip.mul(combined);

                if (clip.w() <= 0.0f) {
                    pickupPromptVisible = false;
                } else {
                    float ndcX = clip.x() / clip.w();
                    float ndcY = clip.y() / clip.w();
                    pickupPromptScreenX = (ndcX * 0.5 + 0.5) * screenWidth;
                    pickupPromptScreenY = (1.0 - (ndcY * 0.5 + 0.5)) * screenHeight;
                    pickupPromptVisible = true;
                }
            }

            if (nearbyPortal == null) {
                portalPromptVisible = false;
            } else {
                Vec3 camPos2 = context.worldState().cameraRenderState.pos;
                double wx2 = nearbyPortal.x, wy2 = nearbyPortal.y + 1.2, wz2 = nearbyPortal.z;
                Vector4f clip2 = new Vector4f(
                        (float) (wx2 - camPos2.x),
                        (float) (wy2 - camPos2.y),
                        (float) (wz2 - camPos2.z),
                        1.0f
                );

                int screenWidth2 = Minecraft.getInstance().getWindow().getGuiScaledWidth();
                int screenHeight2 = Minecraft.getInstance().getWindow().getGuiScaledHeight();
                float aspectRatio2 = (float) screenWidth2 / (float) screenHeight2;
                float fovDegrees2 = Minecraft.getInstance().options.fov().get();

                Matrix4f projectionMatrix2 = new Matrix4f().perspective(
                        (float) Math.toRadians(fovDegrees2), aspectRatio2, 0.05f, 1000f);
                Matrix4f combined2 = new Matrix4f(projectionMatrix2).mul(RenderSystem.getModelViewMatrix());
                clip2.mul(combined2);

                if (clip2.w() <= 0.0f) {
                    portalPromptVisible = false;
                } else {
                    float ndcX2 = clip2.x() / clip2.w();
                    float ndcY2 = clip2.y() / clip2.w();
                    portalPromptScreenX = (ndcX2 * 0.5 + 0.5) * screenWidth2;
                    portalPromptScreenY = (1.0 - (ndcY2 * 0.5 + 0.5)) * screenHeight2;
                    portalPromptVisible = true;
                }
            }

            if (nearbyNpc == null) {
                npcPromptVisible = false;
            } else {
                Vec3 camPos3 = context.worldState().cameraRenderState.pos;
                double[] s = projectToScreen(nearbyNpc.getX(), nearbyNpc.getY() + nearbyNpc.getBbHeight() + 0.5, nearbyNpc.getZ(), camPos3);
                if (s == null) {
                    npcPromptVisible = false;
                } else {
                    npcPromptScreenX = s[0];
                    npcPromptScreenY = s[1];
                    npcPromptVisible = true;
                }
            }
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

        HudRenderCallback.EVENT.register((drawContext, deltaTracker) -> {
            renderPickupPrompt(drawContext);
        });

        HudRenderCallback.EVENT.register((drawContext, deltaTracker) -> ZoneBannerHud.render(drawContext));

        HudRenderCallback.EVENT.register((drawContext, deltaTracker) -> renderPortalPrompt(drawContext));

        HudRenderCallback.EVENT.register((drawContext, deltaTracker) -> renderNpcPrompt(drawContext));

        HudRenderCallback.EVENT.register((drawContext, deltaTracker) -> DialogueHud.render(drawContext));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            CinematicPlayer.tick();
            if (Minecraft.getInstance().player == null) {
                return;
            }

            // --- Avisarle al servidor que ya estamos dentro del mundo (una vez por conexion) ---
            if (!readySignalSent && Minecraft.getInstance().level != null) {
                readyWaitTicks++;
                if (readyWaitTicks >= 10) { // medio segundo ya dentro del mundo
                    readySignalSent = true;
                    ClientPlayNetworking.send(new PlayerActionPayload("client_ready", ""));
                }
            }

            // --- Forzar tercera persona obligatoria (salvo modo construccion) ---
            if (!Enzoland5CameraState.isBuildMode()
                    && Minecraft.getInstance().options.getCameraType() != CameraType.THIRD_PERSON_BACK) {
                Minecraft.getInstance().options.setCameraType(CameraType.THIRD_PERSON_BACK);
            }

            UUID localUuid = Minecraft.getInstance().player.getUUID();

            boolean isLeftDownNow = Minecraft.getInstance().options.keyLeft.isDown();
            boolean isRightDownNow = Minecraft.getInstance().options.keyRight.isDown();

            boolean isOnGround = Minecraft.getInstance().player.onGround();
            boolean isCrouching = Minecraft.getInstance().player.isCrouching();
            boolean inDialogue = DialogueHud.isActive(); // durante un dialogo no hay dash, parry, ataques ni F

            boolean isMovingNow = Minecraft.getInstance().player.walkAnimation.speed() > MOVEMENT_THRESHOLD;
            Enzoland5CameraState.updateMovementZoom(isMovingNow);

            // --- Doble-A: dash izquierda (se permite agachado) ---
            if (isLeftDownNow && !wasLeftDownLastTick) {
                long now = System.currentTimeMillis();
                if (now - lastLeftPressTime <= DOUBLE_TAP_WINDOW_MS && isOnGround && !inDialogue) {
                    if (tryStartDashCooldown(now)) {
                        triggerActionAnimation(localUuid, "dash_left", false, DEFAULT_ACTION_SPEED);
                        ClientPlayNetworking.send(new PlayerActionPayload("dash_left", ""));
                    }
                }
                lastLeftPressTime = now;
            }
            wasLeftDownLastTick = isLeftDownNow;

            // --- Doble-D: dash derecha (reutiliza dash_left espejada; se permite agachado) ---
            if (isRightDownNow && !wasRightDownLastTick) {
                long now = System.currentTimeMillis();
                if (now - lastRightPressTime <= DOUBLE_TAP_WINDOW_MS && isOnGround && !inDialogue) {
                    if (tryStartDashCooldown(now)) {
                        triggerActionAnimation(localUuid, "dash_left", true, DEFAULT_ACTION_SPEED);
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
                    triggerActionAnimation(localUuid, "parry", false, DEFAULT_ACTION_SPEED);
                    ClientPlayNetworking.send(new PlayerActionPayload("parry", ""));
                }
            }

            // --- Bestiario: tecla B, togglea el menu ---
            while (BESTIARY_KEY.consumeClick()) {
                if (Minecraft.getInstance().screen instanceof BestiaryScreen) {
                    Minecraft.getInstance().setScreen(null);
                } else if (Minecraft.getInstance().screen == null) {
                    Minecraft.getInstance().setScreen(new BestiaryScreen());
                    setLocalBookOpen(true);
                }
            }

            // --- Códex: tecla C, togglea el menu ---
            while (CODEX_KEY.consumeClick()) {
                if (Minecraft.getInstance().screen instanceof CodexScreen) {
                    Minecraft.getInstance().setScreen(null);
                } else if (Minecraft.getInstance().screen == null) {
                    Minecraft.getInstance().setScreen(new CodexScreen());
                    setLocalBookOpen(true);
                }
            }

            // --- Mapa: tecla M, togglea el menu ---

            while (MAP_KEY.consumeClick()) {
                if (Minecraft.getInstance().screen instanceof MapScreen) {
                    Minecraft.getInstance().setScreen(null);
                } else if (Minecraft.getInstance().screen == null) {
                    Minecraft.getInstance().setScreen(new MapScreen());
                }
            }

            // --- Combo de ataque (click izquierdo, no se puede agachado) ---
            int currentSlot = Minecraft.getInstance().player.getInventory().getSelectedSlot();
            if (currentSlot != lastWeaponSlot) {
                comboStep = 1;
                attackAnimationRunning = false;
                lastWeaponSlot = currentSlot;
            }

            if (attackAnimationRunning && System.currentTimeMillis() >= attackAnimationEndTime) {
                attackAnimationRunning = false;
                comboStep = comboStep >= 3 ? 1 : comboStep + 1;
            }

            boolean isAttackDownNow = Minecraft.getInstance().options.keyAttack.isDown();
            if (isAttackDownNow && !wasAttackDownLastTick) {
                String weapon = weaponNameForSlot(currentSlot);
                if (weapon != null && !attackAnimationRunning && isOnGround && !isCrouching && !inDialogue) {
                    Map<String, Float> speedMap = weapon.equals("sword") ? SWORD_SPEED : AXE_SPEED;
                    float speed = speedMap.get(String.valueOf(comboStep));
                    String animationName = "attack_" + weapon + "_" + comboStep;

                    attackAnimationRunning = true;
                    attackAnimationEndTime = System.currentTimeMillis() + (long) (1000 / speed);

                    List<LivingEntity> hitTargets = findAttackTargets(ATTACK_RANGE);
                    String hitTargetUuids = hitTargets.isEmpty()
                            ? ""
                            : hitTargets.stream().map(entity -> entity.getUUID().toString()).collect(Collectors.joining(","));

                    triggerActionAnimation(localUuid, animationName, false, speed);
                    ClientPlayNetworking.send(new PlayerActionPayload(animationName, hitTargetUuids));
                }
            }
            wasAttackDownLastTick = isAttackDownNow;

            // --- Rotacion visual del cuerpo (yBodyRot), solo si hay input de movimiento ---
            if (!Enzoland5CameraState.isBuildMode()) {
                if (!lockedBodyYawInitialized) {
                    lockedBodyYaw = Minecraft.getInstance().player.yBodyRot;
                    lockedBodyYawInitialized = true;
                }

                boolean isForwardDownNow = Minecraft.getInstance().options.keyUp.isDown();
                boolean isBackDownNow = Minecraft.getInstance().options.keyDown.isDown();
                boolean isAnyMovementKeyDown = isForwardDownNow || isBackDownNow || isLeftDownNow || isRightDownNow;

                if (isAnyMovementKeyDown) {
                    float targetYaw = (float) Enzoland5CameraState.getCameraYaw();
                    lockedBodyYaw = rotateTowards(lockedBodyYaw, targetYaw, BODY_ROTATION_SPEED_DEGREES_PER_TICK);
                }

                Minecraft.getInstance().player.yBodyRot = lockedBodyYaw;
            }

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

            // --- F: portal (un toque) -> NPC interactuable (un toque) -> pickup (mantener). Durante un dialogo no hace nada ---
            nearbyPortal = inDialogue ? null : findNearbyUsablePortal();
            nearbyNpc = (inDialogue || nearbyPortal != null) ? null : findNearbyInteractableNpc();

            if (inDialogue) {
                nearbyPickup = null;
                pickupHoldTicks = 0;
                while (PICKUP_KEY.consumeClick()) { } // descarta las pulsaciones para que no se disparen al terminar el dialogo
            } else if (nearbyPortal != null) {
                nearbyPickup = null;
                pickupHoldTicks = 0;
                if (PICKUP_KEY.consumeClick()) {
                    Minecraft.getInstance().setScreen(new MapScreen(nearbyPortal.id));
                }
            } else if (nearbyNpc != null) {
                nearbyPickup = null;
                pickupHoldTicks = 0;
                if (PICKUP_KEY.consumeClick()) {
                    NpcClientState.Npc npcData = NpcClientState.get(nearbyNpc.getUUID());
                    if (npcData != null) {
                        ClientPlayNetworking.send(new PlayerActionPayload("npc_interact", npcData.id));
                    }
                }
            } else {
                // --- Pickup con F: buscar la instancia mas cercana no agarrada por mi ---
                nearbyPickup = findNearestPickup();
                boolean canHold = nearbyPickup != null;
                if (canHold && PICKUP_KEY.isDown()) {
                    pickupHoldTicks++;
                    if (pickupHoldTicks >= PICKUP_HOLD_TICKS) {
                        ClientPlayNetworking.send(new PickupCompletePayload(nearbyPickup.id));
                        nearbyPickup.collected.add(Minecraft.getInstance().player.getUUID());
                        pickupHoldTicks = 0;
                    }
                } else {
                    pickupHoldTicks = 0;
                }
            }
        });

        PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(
                ACTION_LAYER_ID,
                10,
                player -> {
                    ActionState actionState = new ActionState();

                    PlayerAnimationController controller = new PlayerAnimationController(player,
                            (ctrl, state, animSetter) -> {
                                actionStates.put(player.getUUID(), actionState);
                                return PlayState.STOP;
                            }
                    );

                    actionState.controller = controller;

                    return controller;
                }
        );
    }

    private static boolean tryStartDashCooldown(long now) {
        if (now - lastDashTriggerTime < DASH_COOLDOWN_MS) {
            System.out.println("[DEBUG] Dash en cooldown, ignorado");
            return false;
        }
        lastDashTriggerTime = now;
        return true;
    }

    private static List<String> splitIds(String csv) {
        return java.util.Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
    }

    public static void triggerActionAnimation(UUID targetUuid, String animationName, boolean mirrored, float speed) {
        triggerActionAnimation(targetUuid, animationName, mirrored, speed, false);
    }

    private static void triggerActionAnimation(UUID targetUuid, String animationName, boolean mirrored, float speed, boolean loop) {
        ActionState actionState = actionStates.get(targetUuid);
        if (actionState == null) {
            System.out.println("[DEBUG] No hay ActionState todavia para " + targetUuid);
            return;
        }

        if (actionState.speedModifier != null) {
            actionState.controller.removeModifier(0);
        }
        actionState.speedModifier = new SpeedModifier(speed);
        actionState.controller.addModifier(actionState.speedModifier, 0);

        if (mirrored && actionState.mirrorModifier == null) {
            actionState.mirrorModifier = new MirrorModifier();
            actionState.controller.addModifier(actionState.mirrorModifier, 1);
        } else if (!mirrored && actionState.mirrorModifier != null) {
            actionState.controller.removeModifier(1);
            actionState.mirrorModifier = null;
        }

        actionState.controller.triggerAnimation(
                loop ? buildLoopActionAnimation(animationName) : buildActionAnimation(animationName));
    }

    private static void setBookStand(UUID uuid, boolean open) {
        if (open) {
            bookOpenPlayers.add(uuid);
            triggerActionAnimation(uuid, "book_stand", false, 1.0f, true);
        } else {
            bookOpenPlayers.remove(uuid);
            ActionState actionState = actionStates.get(uuid);
            if (actionState != null) {
                actionState.controller.stop();
            }
        }
    }

    /** Lo llama el tick al abrir el libro y BestiaryScreen.removed() al cerrarlo. */
    public static void setLocalBookOpen(boolean open) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        UUID id = mc.player.getUUID();
        if (open == bookOpenPlayers.contains(id)) {
            return;
        }
        setBookStand(id, open);
        ClientPlayNetworking.send(new PlayerActionPayload(open ? "book_open" : "book_close", ""));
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

    private static PickupClientState.Instance findNearestPickup() {
        if (Minecraft.getInstance().player == null || Minecraft.getInstance().level == null) return null;
        UUID me = Minecraft.getInstance().player.getUUID();
        double px = Minecraft.getInstance().player.getX();
        double py = Minecraft.getInstance().player.getY();
        double pz = Minecraft.getInstance().player.getZ();

        PickupClientState.Instance best = null;
        double bestDist = PICKUP_RANGE * PICKUP_RANGE;
        for (PickupClientState.Instance inst : PickupClientState.all()) {
            if (inst.collected.contains(me)) continue;
            double dx = inst.x - px, dy = inst.y - py, dz = inst.z - pz;
            double d = dx * dx + dy * dy + dz * dz;
            if (d < bestDist) { bestDist = d; best = inst; }
        }
        return best;
    }

    private static PortalClientState.Portal findNearbyUsablePortal() {
        if (Minecraft.getInstance().player == null) return null;
        double px = Minecraft.getInstance().player.getX();
        double pz = Minecraft.getInstance().player.getZ();
        for (PortalClientState.Portal p : PortalClientState.all()) {
            if (!p.unlocked) continue;
            double dx = p.x - px, dz = p.z - pz;
            if (dx * dx + dz * dz <= PORTAL_USE_RADIUS * PORTAL_USE_RADIUS) return p;
        }
        return null;
    }

    // ------------------------------------------------------------ NPCs
    /** Animacion idle de un Avatar: la propia del tipo de NPC si esta definida, o "stand" para todos los demas. */
    private static String idleAnimationFor(Avatar avatar) {
        NpcClientState.Npc npc = NpcClientState.get(avatar.getUUID());
        if (npc != null) {
            String custom = NPC_IDLE_BY_TYPE.get(npc.type);
            if (custom != null) return custom;
        }
        return "stand";
    }

    /** Proyecta una posicion del mundo a coordenadas de pantalla GUI (null si queda detras de la camara). */
    private static double[] projectToScreen(double wx, double wy, double wz, Vec3 camPos) {
        Vector4f clip = new Vector4f(
                (float) (wx - camPos.x), (float) (wy - camPos.y), (float) (wz - camPos.z), 1.0f);

        int screenWidth = Minecraft.getInstance().getWindow().getGuiScaledWidth();
        int screenHeight = Minecraft.getInstance().getWindow().getGuiScaledHeight();
        float aspectRatio = (float) screenWidth / (float) screenHeight;
        float fovDegrees = Minecraft.getInstance().options.fov().get();

        Matrix4f projectionMatrix = new Matrix4f().perspective(
                (float) Math.toRadians(fovDegrees), aspectRatio, 0.05f, 1000f);
        Matrix4f combined = new Matrix4f(projectionMatrix).mul(RenderSystem.getModelViewMatrix());
        clip.mul(combined);

        if (clip.w() <= 0.0f) return null;
        float ndcX = clip.x() / clip.w();
        float ndcY = clip.y() / clip.w();
        return new double[]{(ndcX * 0.5 + 0.5) * screenWidth, (1.0 - (ndcY * 0.5 + 0.5)) * screenHeight};
    }

    /** El NPC interactuable mas cercano dentro del radio (los que no son interactuables nunca aparecen aca). */
    private static Avatar findNearbyInteractableNpc() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return null;

        Avatar best = null;
        double bestDist = NPC_INTERACT_RADIUS * NPC_INTERACT_RADIUS;
        for (Avatar e : mc.level.getEntitiesOfClass(Avatar.class, mc.player.getBoundingBox().inflate(NPC_INTERACT_RADIUS))) {
            if (e == mc.player) continue;
            NpcClientState.Npc npc = NpcClientState.get(e.getUUID());
            if (npc == null || !npc.interactable) continue;
            double d = e.distanceToSqr(mc.player);
            if (d < bestDist) { bestDist = d; best = e; }
        }
        return best;
    }

    private static void renderNpcPrompt(GuiGraphics drawContext) {
        if (nearbyNpc == null || !npcPromptVisible) return;
        int iconPx = PICKUP_ICON_SIZE * PICKUP_ICON_SCALE;
        int x0 = (int) npcPromptScreenX - iconPx / 2, y0 = (int) npcPromptScreenY - iconPx / 2;
        renderPickupIcon(drawContext, x0, y0, iconPx);
    }

    private static final Identifier PICKUP_KEYCAP = Identifier.fromNamespaceAndPath("enzoland-5-mod", "textures/gui/hud/keycap_base.png");
    private static final Identifier PICKUP_CHECK = Identifier.fromNamespaceAndPath("enzoland-5-mod", "textures/gui/hud/check.png");
    private static final int PICKUP_ICON_SIZE = 14;   // tamaño del sprite en la textura
    private static final int PICKUP_ICON_SCALE = 2;   // cuanto se agranda en pantalla
    private static final int PICKUP_ROSTER_SIZE = 12;
    private static final int PICKUP_ROSTER_GAP = 6;
    private static final int PICKUP_BORDER_PAD = 1;
    private static final int PICKUP_BORDER_THICKNESS = 4;

    private static void renderPickupPrompt(GuiGraphics drawContext) {
        PickupClientState.Instance inst = getNearbyPickup();
        if (inst == null || !pickupPromptVisible) return;

        int iconPx = PICKUP_ICON_SIZE * PICKUP_ICON_SCALE;
        int cx = (int) pickupPromptScreenX;
        int cy = (int) pickupPromptScreenY;
        int x0 = cx - iconPx / 2, y0 = cy - iconPx / 2;

        renderPickupIcon(drawContext, x0, y0, iconPx);
        renderPickupBorder(drawContext, x0, y0, iconPx);
        renderPickupRoster(drawContext, inst, cx, y0 - PICKUP_ROSTER_SIZE - PICKUP_ROSTER_GAP);
    }

    private static void renderPortalPrompt(GuiGraphics drawContext) {
        if (nearbyPortal == null || !portalPromptVisible) return;
        int iconPx = PICKUP_ICON_SIZE * PICKUP_ICON_SCALE;
        int x0 = (int) portalPromptScreenX - iconPx / 2, y0 = (int) portalPromptScreenY - iconPx / 2;
        renderPickupIcon(drawContext, x0, y0, iconPx);
    }

    private static void renderPickupIcon(GuiGraphics drawContext, int x0, int y0, int iconPx) {
        drawContext.blit(PICKUP_KEYCAP, x0, y0, x0 + iconPx, y0 + iconPx, 0f, 1f, 0f, 1f);

        var font = Minecraft.getInstance().font;
        Component letter = Component.literal("F").withStyle(ChatFormatting.BOLD);
        float textScale = 1.6f;
        int rawWidth = font.width(letter);
        int cx = x0 + iconPx / 2;
        int cy = y0 + iconPx / 2;

        drawContext.pose().pushMatrix();
        drawContext.pose().translate(cx - (rawWidth * textScale) / 2f, cy - 4f * textScale);
        drawContext.pose().scale(textScale, textScale);
        drawContext.drawString(font, letter, 0, 0, 0xFFFFFFFF, false);
        drawContext.pose().popMatrix();
    }

    private static void renderPickupBorder(GuiGraphics drawContext, int x0, int y0, int iconPx) {
        float progress = getPickupHoldTicks() / (float) getPickupHoldTicksRequired();
        if (progress <= 0f) return;

        int pad = PICKUP_BORDER_PAD;
        int t = PICKUP_BORDER_THICKNESS;
        int bx0 = x0 - pad, by0 = y0 - pad;
        int bx1 = x0 + iconPx + pad, by1 = y0 + iconPx + pad;

        int width = bx1 - bx0, height = by1 - by0;
        int perimeter = 2 * width + 2 * height;
        int filled = (int) (perimeter * progress);
        int color = 0xFFFFFFFF;
        int remaining = filled;

        int top = Math.min(remaining, width);
        drawContext.fill(bx0, by0, bx0 + top, by0 + t, color);
        remaining -= top;

        if (remaining > 0) {
            int right = Math.min(remaining, height);
            drawContext.fill(bx1 - t, by0, bx1, by0 + right, color);
            remaining -= right;
        }
        if (remaining > 0) {
            int bottom = Math.min(remaining, width);
            drawContext.fill(bx1 - bottom, by1 - t, bx1, by1, color);
            remaining -= bottom;
        }
        if (remaining > 0) {
            int left = Math.min(remaining, height);
            drawContext.fill(bx0, by1 - left, bx0 + t, by1, color);
        }
    }

    private static void renderPickupRoster(GuiGraphics g, PickupClientState.Instance inst, int cx, int topY) {
        var onlinePlayers = Minecraft.getInstance().level.players();
        FeaturedPlayers.update(onlinePlayers);

        List<UUID> uuids = new ArrayList<>();
        Map<UUID, PlayerSkin> skins = new LinkedHashMap<>();
        Set<UUID> onlineUuids = new HashSet<>();

        for (var p : onlinePlayers) {
            onlineUuids.add(p.getUUID());
            uuids.add(p.getUUID());
            skins.put(p.getUUID(), p.getSkin());
        }
        for (String name : FeaturedPlayers.names()) {
            UUID uuid = FeaturedPlayers.resolvedUuid(name);
            if (uuid == null || onlineUuids.contains(uuid)) continue; // nunca visto esta sesion, o ya esta en la lista
            uuids.add(uuid);
            skins.put(uuid, FeaturedPlayers.cachedSkin(uuid));
        }

        int size = PICKUP_ROSTER_SIZE;
        int gap = PICKUP_ROSTER_GAP;
        int totalW = uuids.size() * size + (uuids.size() - 1) * gap;
        int x = cx - totalW / 2;

        for (UUID uuid : uuids) {
            PlayerSkin skin = skins.get(uuid);
            boolean offline = !onlineUuids.contains(uuid);

            if (skin != null) {
                PlayerFaceRenderer.draw(g, skin, x, topY, size);
            } else {
                g.fill(x, topY, x + size, topY + size, 0xFF3A3A3A); // todavia no se le vio la skin esta sesion
            }

            if (PickupClientState.isCollectedBy(inst, uuid)) {
                drawCheckBadge(g, x, topY, size);
            } else {
                g.fill(x, topY, x + size, topY + size, offline ? 0xA0000000 : 0x80000000);
            }
            x += size + gap;
        }
    }

    private static final int[][] CHECK_GLYPH = {
            {0, 3}, {1, 4}, {2, 5}, {3, 4}, {4, 3}, {5, 2}, {6, 1}
    };

    private static void drawCheckBadge(GuiGraphics g, int x, int y, int size) {
        int checkSize = Math.round(size * 0.6f);
        int cx = x + (size - checkSize) / 2 + 1;
        int cy = y + (size - checkSize) / 2;
        g.blit(PICKUP_CHECK, cx, cy, cx + checkSize, cy + checkSize, 0f, 1f, 0f, 1f);
    }

    public static PickupClientState.Instance getNearbyPickup() { return nearbyPickup; }
    public static int getPickupHoldTicks() { return pickupHoldTicks; }
    public static int getPickupHoldTicksRequired() { return PICKUP_HOLD_TICKS; }
}