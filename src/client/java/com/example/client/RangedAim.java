package com.example.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.player.AbstractClientPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Anima el arco y la ballesta segun quien esta manteniendo el click derecho.
 * Minecraft ya sincroniza eso entre jugadores, no hace falta ningun payload.
 */
public final class RangedAim {
    // Mismos valores que RangedSkills en el plugin
    private static final int BOW_CHARGE_TICKS = 7;
    private static final int CROSSBOW_CHARGE_TICKS = 20;

    private record Aim(String weapon, int ticks) {}

    private static final Map<UUID, Aim> aiming = new HashMap<>();

    private RangedAim() {}

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.level == null) {
                aiming.clear();
                return;
            }
            for (AbstractClientPlayer player : client.level.players()) {
                String weapon = null;
                if (player.isUsingItem() && Weapons.isRanged(player.getUseItem())) {
                    weapon = Weapons.type(player.getUseItem());
                }
                UUID uuid = player.getUUID();
                Aim before = aiming.get(uuid);
                if (weapon != null) {
                    if (before == null) ActionAnimations.playHold(uuid, "attack_" + weapon + "_1");
                    aiming.put(uuid, new Aim(weapon, player.getTicksUsingItem()));
                } else if (before != null) {
                    aiming.remove(uuid);
                    boolean shot = before.ticks() >= (before.weapon().equals("crossbow") ? CROSSBOW_CHARGE_TICKS : BOW_CHARGE_TICKS);
                    if (shot) ActionAnimations.play(uuid, "attack_" + before.weapon() + "_1_release", false, 1.0f, false);
                    else ActionAnimations.stop(uuid);
                }
            }
        });
    }
}
