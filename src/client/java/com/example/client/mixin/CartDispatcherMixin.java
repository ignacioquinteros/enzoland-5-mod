package com.example.client.mixin;

import com.example.client.cart.CartAnimatable;
import com.example.client.cart.CartClient;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import software.bernie.geckolib.renderer.base.GeoRenderState;

/** Dibuja la carreta en lugar de su soporte de armadura. */
@Mixin(EntityRenderDispatcher.class)
public class CartDispatcherMixin {

    @Inject(method = "getRenderer(Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/client/renderer/entity/EntityRenderer;",
            at = @At("HEAD"), cancellable = true)
    private void enzoland5$carretaPorEntidad(Entity entity, CallbackInfoReturnable<EntityRenderer<?, ?>> cir) {
        CartClient.Info info = CartClient.get(entity.getUUID());
        if (info != null && CartClient.renderer(info.model()) != null) {
            cir.setReturnValue(CartClient.renderer(info.model()));
        }
    }

    @Inject(method = "getRenderer(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;)Lnet/minecraft/client/renderer/entity/EntityRenderer;",
            at = @At("HEAD"), cancellable = true)
    private void enzoland5$carretaPorEstado(EntityRenderState state, CallbackInfoReturnable<EntityRenderer<?, ?>> cir) {
        if ((Object) state instanceof GeoRenderState geo) {
            String model = geo.getGeckolibData(CartAnimatable.MODEL);
            if (model != null) cir.setReturnValue(CartClient.renderer(model));
        }
    }
}