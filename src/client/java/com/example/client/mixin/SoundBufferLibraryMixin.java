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
 * Cuando una cinematica reproduce un sonido, el motor pide su stream a esta clase: aca se le recorta el inicio
 * (si el audio arranca a mitad del archivo) y se le agrega el reverb al audio decodificado.
 */
@Mixin(SoundBufferLibrary.class)
public class SoundBufferLibraryMixin {

    @Inject(method = "getStream", at = @At("RETURN"), cancellable = true)
    private void enzoland5$cinematicAudio(Identifier identifier, boolean looping,
                                          CallbackInfoReturnable<CompletableFuture<AudioStream>> cir) {
        float reverb = CinematicPlayer.consumeStreamReverb();
        double offset = CinematicPlayer.consumeStreamOffset();
        if (reverb <= 0.01f && offset <= 0.001) return;
        cir.setReturnValue(cir.getReturnValue().thenApply(stream -> CinematicPlayer.wrapStream(stream, reverb, offset)));
    }
}
