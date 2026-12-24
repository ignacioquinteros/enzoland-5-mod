package com.example.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Items;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** El escudo se desvanece en fuego verde al atacar, esquivar o disparar, y vuelve al terminar. */
public final class ShieldFx {
    private static final int LINGER_TICKS = 8; // evita que parpadee entre golpes de un combo

    private static final Map<UUID, Integer> hidden = new HashMap<>(); // ticks que le quedan escondido

    private ShieldFx() {}

    public static boolean isHidden(UUID uuid) {
        return hidden.containsKey(uuid);
    }

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.level == null) {
                hidden.clear();
                return;
            }
            for (AbstractClientPlayer player : client.level.players()) {
                if (!player.getOffhandItem().is(Items.SHIELD)) continue;
                UUID uuid = player.getUUID();
                boolean busy = ActionAnimations.hidesShield(uuid)
                        || (player.isUsingItem() && Weapons.isRanged(player.getUseItem()));
                Integer left = hidden.get(uuid);
                if (busy) {
                    if (left == null) burst(client.level, player);
                    hidden.put(uuid, LINGER_TICKS);
                } else if (left != null) {
                    if (left > 0) hidden.put(uuid, left - 1);
                    else {
                        hidden.remove(uuid);
                        burst(client.level, player);
                    }
                }
            }
        });
    }

    private static void burst(ClientLevel level, AbstractClientPlayer player) {
        double yaw = Math.toRadians(player.yBodyRot);
        double x = player.getX() + Math.cos(yaw) * 0.45;
        double z = player.getZ() + Math.sin(yaw) * 0.45;
        double y = player.getY() + 1.0;
        RandomSource random = level.getRandom();
        for (int i = 0; i < 18; i++) {
            level.addParticle(ParticleTypes.COPPER_FIRE_FLAME,
                    x + (random.nextDouble() - 0.5) * 0.4,
                    y + (random.nextDouble() - 0.5) * 0.8,
                    z + (random.nextDouble() - 0.5) * 0.4,
                    (random.nextDouble() - 0.5) * 0.02, 0.01, (random.nextDouble() - 0.5) * 0.02);
        }
    }
}