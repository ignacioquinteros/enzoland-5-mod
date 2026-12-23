package com.example.client.rey;

import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.phys.AABB;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;
import software.bernie.geckolib.renderer.base.GeoRenderState;

public class ReyRenderer<R extends LivingEntityRenderState & GeoRenderState>
        extends GeoReplacedEntityRenderer<ReyAnimatable, Mannequin, R> {

    public ReyRenderer(EntityRendererProvider.Context context) {
        super(context,
                new DefaultedEntityGeoModel<>(Identifier.fromNamespaceAndPath("enzoland-5-mod", "rey")),
                new ReyAnimatable());
        this.shadowRadius = 1.2f;
    }

    @Override
    public void addRenderData(ReyAnimatable animatable, Mannequin entity, R renderState, float partialTick) {
        renderState.addGeckolibData(ReyAnimatable.POSE, ReyClient.poseOf(entity.getUUID()));
        renderState.addGeckolibData(ReyAnimatable.FADING, ReyClient.spawnAlpha(entity.getUUID()) < 1f);
    }

    /** Transparencia mientras se materializa. */
    @Override
    public int getRenderColor(ReyAnimatable animatable, Mannequin entity, float partialTick) {
        int color = super.getRenderColor(animatable, entity, partialTick);
        int alpha = Math.round((color >>> 24) * ReyClient.spawnAlpha(entity.getUUID()));
        return (alpha << 24) | (color & 0x00FFFFFF);
    }

    @Override
    public RenderType getRenderType(R renderState, Identifier texture) {
        if (renderState.getOrDefaultGeckolibData(ReyAnimatable.FADING, false)) {
            return RenderTypes.entityTranslucent(texture);
        }
        return super.getRenderType(renderState, texture);
    }

    /** El rey no muestra etiqueta: debajo hay un Mannequin y saldria "Maniqui". */
    @Override
    public boolean shouldShowName(Mannequin entity, double distToCameraSq) {
        return false;
    }

    /** El modelo mide mas de 4 bloques: sin esto desaparece cuando los pies salen de la pantalla. */
    @Override
    protected AABB getBoundingBoxForCulling(Mannequin entity) {
        return super.getBoundingBoxForCulling(entity).inflate(2.0, 3.5, 2.0);
    }
}