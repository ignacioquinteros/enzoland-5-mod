package com.example.client.mixin;

import net.minecraft.client.particle.SingleQuadParticle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Para poder inclinar la particula de barrido. */
@Mixin(SingleQuadParticle.class)
public interface SingleQuadParticleAccessor {

    @Accessor("roll")
    void enzoland5$setRoll(float roll);

    @Accessor("oRoll")
    void enzoland5$setOldRoll(float roll);
}
