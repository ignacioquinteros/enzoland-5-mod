package com.example.client.mixin;

import net.minecraft.client.sounds.MusicManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Apaga la musica de fondo de Minecraft vanilla (menu, mundo, cuevas...): el MusicManager nunca elige ni arranca pistas.
 * Los discos de jukebox y los demas sonidos no se tocan. La musica de las cinematicas se reproduce aparte.
 */
@Mixin(MusicManager.class)
public class MusicManagerMixin {

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void enzoland5$noVanillaMusic(CallbackInfo ci) {
        ci.cancel();
    }
}
