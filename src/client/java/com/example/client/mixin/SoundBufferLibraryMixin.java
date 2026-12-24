package com.example.client.mixin;

import com.example.client.CinematicPlayer;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;

/**
 * Cuando una cinematica reproduce un sonido con reverb, el motor pide su stream a esta clase:
 * aca se le agrega el reverb al audio decodificado.
 */
@Mixin(SoundBufferLibrary.class)
public class SoundBufferLibraryMixin {

    @Inject(method = "getStream", at = @At("RETURN"), cancellable = true)
    private void enzoland5$addReverb(Identifier identifier, boolean looping,
                                     CallbackInfoReturnable<CompletableFuture<AudioStream>> cir) {
        float reverb = CinematicPlayer.consumeStreamReverb();
        if (reverb <= 0.01f) return;
        cir.setReturnValue(cir.getReturnValue().thenApply(stream -> CinematicPlayer.wrapReverb(stream, reverb)));
    }
}
