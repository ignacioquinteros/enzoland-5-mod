package com.example.client.canid;

import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.monster.zombie.Husk;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;
import software.bernie.geckolib.renderer.base.GeoRenderState;

public class CanidRenderer<R extends LivingEntityRenderState & GeoRenderState>
        extends GeoReplacedEntityRenderer<CanidAnimatable, Husk, R> {

    private final int level;

    public CanidRenderer(EntityRendererProvider.Context context, int level) {
        super(context,
                new DefaultedEntityGeoModel<>(Identifier.fromNamespaceAndPath("enzoland-5-mod", "canid_" + level)),
                new CanidAnimatable());
        this.level = level;
        this.shadowRadius = 0.6f;
    }

    @Override
    public void addRenderData(CanidAnimatable animatable, Husk entity, R renderState, float partialTick) {
        CanidClient.Info info = CanidClient.get(entity.getUUID());
        renderState.addGeckolibData(CanidAnimatable.LEVEL, level);
        renderState.addGeckolibData(CanidAnimatable.ANIMATION, info == null ? "idle" : info.animation());
    }

    @Override
    public boolean shouldShowName(Husk entity, double distToCameraSq) {
        return false;
    }
}