package com.example.client;

import com.zigythebird.playeranim.animation.PlayerAnimationController;
import com.zigythebird.playeranim.animation.PlayerRawAnimationBuilder;
import com.zigythebird.playeranim.api.PlayerAnimationFactory;
import com.zigythebird.playeranimcore.animation.layered.modifier.AdjustmentModifier;
import com.zigythebird.playeranimcore.math.Vec3f;
import com.zigythebird.playeranimcore.animation.layered.modifier.MirrorModifier;
import com.zigythebird.playeranimcore.animation.layered.modifier.SpeedModifier;
import com.zigythebird.playeranimcore.enums.PlayState;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.resources.Identifier;
import com.zigythebird.playeranimcore.animation.*;

/** Capa de animaciones de accion (ataques, dash, parry, libro, gestos de NPCs). */
public final class ActionAnimations {

    static final float DEFAULT_SPEED = 1.6f; // dash/parry

    private static class ActionState {
        AnimationController controller;
        MirrorModifier mirrorModifier;
        SpeedModifier speedModifier;
    }

    private static final Map<UUID, ActionState> actionStates = new LinkedHashMap<>();

    private static final Map<UUID, String> loops = new HashMap<>();

    /** Ultima animacion pedida a cada jugador, para saber cuando esconder el escudo. */
    private static final Map<UUID, String> current = new HashMap<>();

    private ActionAnimations() {}

    static boolean hidesShield(UUID uuid) {
        ActionState state = actionStates.get(uuid);
        String name = current.get(uuid);
        return state != null && name != null && state.controller.isActive()
                && (name.startsWith("attack_") || name.startsWith("dash_"));
    }

    public static void register() {
        PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(
                Enzoland5MODClient.ACTION_LAYER_ID,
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

                    // Mientras apunta, brazos y cabeza siguen la altura de la mira.
                    controller.addModifierLast(new AdjustmentModifier(bone -> {
                        boolean aiming = player.isUsingItem() && Weapons.isRanged(player.getUseItem());
                        if (!aiming || !(bone.equals("right_arm") || bone.equals("left_arm") || bone.equals("head"))) {
                            return Optional.empty();
                        }
                        float pitch = (float) Math.toRadians(player.getXRot());
                        return Optional.of(new AdjustmentModifier.PartModifier(new Vec3f(pitch, 0, 0), Vec3f.ZERO));
                    }));

                    return controller;
                }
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

    static float speedForAction(String action) {
        if (action.startsWith("npc_")) {
            return 1.0f; // gestos de NPCs: a velocidad normal
        }
        if (action.startsWith("attack_sword_")) {
            return CombatClient.SWORD_SPEED.get(action.substring("attack_sword_".length()));
        }
        if (action.startsWith("attack_axe_")) {
            return CombatClient.AXE_SPEED.get(action.substring("attack_axe_".length()));
        }
        if (action.startsWith("attack_spear_")) {
            return CombatClient.SPEAR_SPEED.get(action.substring("attack_spear_".length()));
        }
        if (action.startsWith("attack_mace_")) {
            return CombatClient.MACE_SPEED.get(action.substring("attack_mace_".length()));
        }
        return DEFAULT_SPEED; // dash_left, dash_right, parry
    }


    /** Reproduce una vez y se queda en la ultima pose (arco o ballesta tensados). */
    static void playHold(UUID uuid, String animationName) {
        ActionState actionState = actionStates.get(uuid);
        if (actionState == null) return;
        play(uuid, animationName, false, 1.0f, false); // deja los modificadores como corresponde
        current.put(uuid, animationName);
        actionState.controller.triggerAnimation(PlayerRawAnimationBuilder.begin()
                .then(Identifier.fromNamespaceAndPath("enzoland-5-mod", animationName), Animation.LoopType.HOLD_ON_LAST_FRAME)
                .build());
    }

    /** Animaciones de trabajo de NPCs. El servidor reenvia la orden cada tanto. */
    static void loop(UUID uuid, String name) {
        ActionState actionState = actionStates.get(uuid);
        if (actionState == null) return;
        if (name.equals("stop")) {
            if (loops.remove(uuid) != null) actionState.controller.stop();
            return;
        }
        if (name.equals(loops.get(uuid)) && actionState.controller.isActive()) return;
        loops.put(uuid, name);
        play(uuid, name, false, 1.0f, true);
    }

    static void play(UUID targetUuid, String animationName, boolean mirrored, float speed, boolean loop) {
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

        current.put(targetUuid, animationName);
        actionState.controller.triggerAnimation(
                loop ? buildLoopActionAnimation(animationName) : buildActionAnimation(animationName));
    }

    static void stop(UUID uuid) {
        ActionState actionState = actionStates.get(uuid);
        if (actionState != null) {
            actionState.controller.stop();
        }
    }
}