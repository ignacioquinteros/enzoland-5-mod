package com.example.client.mixin;

import net.minecraft.client.entity.ClientMannequin;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Permite ponerle a un actor la skin de un jugador real (el metodo es privado en vanilla). */
@Mixin(ClientMannequin.class)
public interface ClientMannequinAccessor {

    @Invoker("setSkin")
    void invokeSetSkin(PlayerSkin skin);
}
