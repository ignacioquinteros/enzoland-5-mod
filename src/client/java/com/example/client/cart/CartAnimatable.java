package com.example.client.cart;

import net.minecraft.world.entity.EntityType;
import software.bernie.geckolib.animatable.GeoReplacedEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animatable.manager.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.constant.dataticket.DataTicket;
import software.bernie.geckolib.util.GeckoLibUtil;

public class CartAnimatable implements GeoReplacedEntity {
    public static final DataTicket<String> MODEL = DataTicket.create("enzoland_cart_model", String.class);
    public static final DataTicket<String> ANIMATION = DataTicket.create("enzoland_cart_animation", String.class);

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<CartAnimatable>("main", 4, test -> {
            String model = test.getDataOrDefault(MODEL, "carreta_grande");
            String name = test.getDataOrDefault(ANIMATION, "idle");
            RawAnimation animation = name.equals("start") || name.equals("stop")
                    ? RawAnimation.begin().thenPlayAndHold("animation." + model + "." + name)
                    : RawAnimation.begin().thenLoop("animation." + model + "." + name);
            return test.setAndContinue(animation);
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    @Override
    public EntityType<?> getReplacingEntityType() {
        return EntityType.ARMOR_STAND;
    }
}