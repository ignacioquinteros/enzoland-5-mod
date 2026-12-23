package com.example.client.mixin;

import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.component.ResolvableProfile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Permite asignar el perfil (skin) de un Mannequin, que en vanilla es un metodo privado. */
@Mixin(Mannequin.class)
public interface MannequinAccessor {

    @Invoker("setProfile")
    void invokeSetProfile(ResolvableProfile profile);
}
