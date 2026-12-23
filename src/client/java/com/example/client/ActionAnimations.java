package com.example.client;

import com.zigythebird.playeranim.animation.PlayerAnimationController;
import com.zigythebird.playeranim.animation.PlayerRawAnimationBuilder;
import com.zigythebird.playeranim.api.PlayerAnimationFactory;
import com.zigythebird.playeranimcore.animation.layered.modifier.MirrorModifier;
import com.zigythebird.playeranimcore.animation.layered.modifier.SpeedModifier;
import com.zigythebird.playeranimcore.enums.PlayState;
import java.util.LinkedHashMap;
import java.util.Map;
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

    private ActionAnimations() {}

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
        return DEFAULT_SPEED; // dash_left, dash_right, parry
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