package com.example.client.mixin;

import com.example.client.CombatClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Con un arma de Enzoland el click izquierdo es solo del combo: sin golpe ni brazo de Minecraft. */
@Mixin(Minecraft.class)
public class NoVanillaAttackMixin {

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void enzoland5$sinGolpeVanilla(CallbackInfoReturnable<Boolean> cir) {
        if (CombatClient.blocksVanillaAttack((Minecraft) (Object) this)) cir.setReturnValue(false);
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void enzoland5$sinGolpeSostenido(boolean leftClick, CallbackInfo ci) {
        if (CombatClient.blocksVanillaAttack((Minecraft) (Object) this)) ci.cancel();
    }
}