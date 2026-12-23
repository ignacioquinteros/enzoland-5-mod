package com.example.client.mixin;

import com.example.client.rey.ReyClient;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Dibuja el modelo GeckoLib del rey en lugar de su Mannequin. */
@Mixin(EntityRenderDispatcher.class)
public class ReyDispatcherMixin {

    @Inject(method = "getRenderer(Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/client/renderer/entity/EntityRenderer;",
            at = @At("HEAD"), cancellable = true)
    private void enzoland5$reyPorEntidad(Entity entity, CallbackInfoReturnable<EntityRenderer<?, ?>> cir) {
        if (ReyClient.renderer() != null && ReyClient.isRey(entity)) {
            cir.setReturnValue(ReyClient.renderer());
        }
    }

    @Inject(method = "getRenderer(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;)Lnet/minecraft/client/renderer/entity/EntityRenderer;",
            at = @At("HEAD"), cancellable = true)
    private void enzoland5$reyPorEstado(EntityRenderState state, CallbackInfoReturnable<EntityRenderer<?, ?>> cir) {
        // Los maniquies normales usan AvatarRenderState; el del rey no.
        if (ReyClient.renderer() != null && state.entityType == EntityType.MANNEQUIN
                && !(state instanceof AvatarRenderState)) {
            cir.setReturnValue(ReyClient.renderer());
        }
    }
}
