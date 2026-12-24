package com.example.client.mixin;

import net.minecraft.world.entity.HumanoidArm;
import com.example.client.ShieldFx;
import com.example.client.Enzoland5MODClient;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ArmedEntityRenderState.class)
public class ArmedEntityRenderStateMixin {

    // Un papel comun con el aspecto del libro. Solo existe para dibujarse, nunca esta en ningun inventario.
    private static ItemStack bookStack;

    private static ItemStack getBookStack() {
        if (bookStack == null) {
            bookStack = new ItemStack(Items.PAPER);
            bookStack.set(DataComponents.ITEM_MODEL,
                    Identifier.fromNamespaceAndPath("enzoland-5-mod", "bestiary_book"));
        }
        return bookStack;
    }

    @Inject(method = "extractArmedEntityRenderState", at = @At("RETURN"))
    private static void enzoland5$hideShield(LivingEntity entity, ArmedEntityRenderState state,
                                             ItemModelResolver resolver, float partialTick, CallbackInfo ci) {
        if (ShieldFx.isHidden(entity.getUUID()) && entity.getOffhandItem().is(Items.SHIELD)) {
            if (entity.getMainArm() == HumanoidArm.RIGHT) state.leftHandItemState.clear();
            else state.rightHandItemState.clear();
        }
    }

    @Inject(method = "extractArmedEntityRenderState", at = @At("RETURN"))
    private static void enzoland5$showBook(LivingEntity entity, ArmedEntityRenderState state,
                                           ItemModelResolver resolver, float partialTick, CallbackInfo ci) {
        if (!Enzoland5MODClient.isBookOpen(entity.getUUID())) {
            return;
        }
        ItemStack book = getBookStack();
        resolver.updateForLiving(state.rightHandItemState, book, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, entity);
        state.rightHandItemStack = book;
    }
}