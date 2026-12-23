package com.example.client.mixin;

import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Camera.class)
public interface CameraAccessor {
    @Invoker("move")
    void invokeMove(float forward, float up, float sideways);

    @Invoker("setPosition")
    void invokeSetPosition(double x, double y, double z);
}