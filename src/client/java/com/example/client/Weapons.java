package com.example.client;

import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** Que arma es cada item: se decide por su modelo (item_model), no por el material ni el slot. */
final class Weapons {
    private Weapons() {}

    /** sword, axe, spear, mace, bow, crossbow, o null si no es un arma de Enzoland. */
    static String type(ItemStack stack) {
        Identifier model = stack.get(DataComponents.ITEM_MODEL);
        if (model == null || !model.getNamespace().equals("enzoland-5-mod")) return null;
        return switch (model.getPath()) {
            case "espada_enzoland" -> "sword";
            case "hacha_enzoland" -> "axe";
            case "lanza_enzoland" -> "spear";
            case "mazo_enzoland" -> "mace";
            case "arco_runico" -> "bow";
            case "ballesta_runica" -> "crossbow";
            default -> null;
        };
    }

    static boolean isRanged(ItemStack stack) {
        String type = type(stack);
        return "bow".equals(type) || "crossbow".equals(type);
    }
}
