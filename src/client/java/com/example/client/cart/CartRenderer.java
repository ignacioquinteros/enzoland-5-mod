package com.example.client.cart;

import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.AABB;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;
import software.bernie.geckolib.renderer.base.GeoRenderState;

public class CartRenderer<R extends LivingEntityRenderState & GeoRenderState>
        extends GeoReplacedEntityRenderer<CartAnimatable, ArmorStand, R> {

    private final String model;

    public CartRenderer(EntityRendererProvider.Context context, String model) {
        super(context,
                new DefaultedEntityGeoModel<>(Identifier.fromNamespaceAndPath("enzoland-5-mod", model)),
                new CartAnimatable());
        this.model = model;
    }

    @Override
    public void addRenderData(CartAnimatable animatable, ArmorStand entity, R renderState, float partialTick) {
        CartClient.Info info = CartClient.get(entity.getUUID());
        renderState.addGeckolibData(CartAnimatable.MODEL, model);
        renderState.addGeckolibData(CartAnimatable.ANIMATION, info == null ? "idle" : info.animation());
    }

    /** Sin etiqueta: debajo hay un soporte de armadura y saldria su nombre. */
    @Override
    public boolean shouldShowName(ArmorStand entity, double distToCameraSq) {
        return false;
    }

    /** La carreta es mucho mas grande que el soporte: sin esto desaparece al mirar de costado. */
    @Override
    protected AABB getBoundingBoxForCulling(ArmorStand entity) {
        return super.getBoundingBoxForCulling(entity).inflate(8.0, 4.0, 8.0);
    }
}