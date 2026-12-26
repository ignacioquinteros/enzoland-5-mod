package com.example.client.canid;

import net.minecraft.world.entity.EntityType;
import software.bernie.geckolib.animatable.GeoReplacedEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animatable.manager.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.constant.dataticket.DataTicket;
import software.bernie.geckolib.util.GeckoLibUtil;

public class CanidAnimatable implements GeoReplacedEntity {
    public static final DataTicket<Integer> LEVEL = DataTicket.create("enzoland_canid_level", Integer.class);
    public static final DataTicket<String> ANIMATION = DataTicket.create("enzoland_canid_animation", String.class);

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<CanidAnimatable>("main", 3, test -> {
            String name = test.getDataOrDefault(ANIMATION, "idle");
            String full = "animation.canid_" + test.getDataOrDefault(LEVEL, 1) + "." + name;
            boolean once = name.startsWith("attack_") || name.equals("dodge") || name.equals("recoil");
            return test.setAndContinue(once
                    ? RawAnimation.begin().thenPlayAndHold(full)
                    : RawAnimation.begin().thenLoop(full));
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    @Override
    public EntityType<?> getReplacingEntityType() {
        return EntityType.HUSK;
    }
}