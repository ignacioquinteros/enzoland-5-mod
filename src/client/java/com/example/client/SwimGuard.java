package com.example.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;

/** El arco y la ballesta no se usan nadando. */
public final class SwimGuard {

    private SwimGuard() {}

    private static boolean swimming(Player player) {
        return player.isSwimming() || (player.isInWater() && !player.onGround());
    }

    public static void register() {
        UseItemCallback.EVENT.register((player, level, hand) ->
                swimming(player) && Weapons.isRanged(player.getItemInHand(hand))
                        ? InteractionResult.FAIL : InteractionResult.PASS);

        // Si se mete al agua con el arco tensado, lo suelta (el servidor no dispara)
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player != null && client.gameMode != null && client.player.isUsingItem()
                    && Weapons.isRanged(client.player.getUseItem()) && swimming(client.player)) {
                client.gameMode.releaseUsingItem(client.player);
            }
        });
    }
}