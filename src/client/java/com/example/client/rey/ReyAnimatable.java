package com.example.client.rey;

import net.minecraft.world.entity.EntityType;
import software.bernie.geckolib.animatable.GeoReplacedEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animatable.manager.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.constant.dataticket.DataTicket;
import software.bernie.geckolib.util.GeckoLibUtil;

/** El rey como modelo GeckoLib que reemplaza el dibujo de su Mannequin. */
public class ReyAnimatable implements GeoReplacedEntity {
    public static final DataTicket<String> POSE = DataTicket.create("enzoland_rey_pose", String.class);

    public static final DataTicket<Boolean> FADING = DataTicket.create("enzoland_rey_fading", Boolean.class);

    private static final RawAnimation STAND = RawAnimation.begin().thenLoop("animation.rey.stand");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.rey.walk");
    private static final RawAnimation SIT = RawAnimation.begin().thenLoop("animation.rey.sit");
    private static final RawAnimation SIT_TRONE = RawAnimation.begin().thenLoop("animation.rey.sit_trone");
    private static final RawAnimation SPAWN = RawAnimation.begin().thenPlayAndHold("animation.rey.spawn");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<ReyAnimatable>("main", 5, test -> {
            String pose = test.getDataOrDefault(POSE, "stand");
            return test.setAndContinue(switch (pose) {
                case "walk" -> WALK;
                case "sit" -> SIT;
                case "sit_trone" -> SIT_TRONE;
                case "spawn" -> SPAWN;
                default -> test.isMoving() ? WALK : STAND;
            });
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    @Override
    public EntityType<?> getReplacingEntityType() {
        return EntityType.MANNEQUIN;
    }
}