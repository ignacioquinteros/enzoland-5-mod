package com.example.client.mixin;

import com.example.client.canid.CanidAnimatable;
import com.example.client.canid.CanidClient;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import software.bernie.geckolib.renderer.base.GeoRenderState;

/** Dibuja al Canid en lugar del husk que tiene debajo. */
@Mixin(EntityRenderDispatcher.class)
public class CanidDispatcherMixin {

    @Inject(method = "getRenderer(Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/client/renderer/entity/EntityRenderer;",
            at = @At("HEAD"), cancellable = true)
    private void enzoland5$canidPorEntidad(Entity entity, CallbackInfoReturnable<EntityRenderer<?, ?>> cir) {
        CanidClient.Info info = CanidClient.get(entity.getUUID());
        if (info != null && CanidClient.renderer(info.level()) != null) {
            cir.setReturnValue(CanidClient.renderer(info.level()));
        }
    }

    @Inject(method = "getRenderer(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;)Lnet/minecraft/client/renderer/entity/EntityRenderer;",
            at = @At("HEAD"), cancellable = true)
    private void enzoland5$canidPorEstado(EntityRenderState state, CallbackInfoReturnable<EntityRenderer<?, ?>> cir) {
        if ((Object) state instanceof GeoRenderState geo) {
            Integer level = geo.getGeckolibData(CanidAnimatable.LEVEL);
            if (level != null) cir.setReturnValue(CanidClient.renderer(level));
        }
    }
}