package com.example.client.cart;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.world.entity.EntityType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class CartClient {

    public record Info(String model, String animation) {}

    private static final Map<UUID, Info> CARTS = new HashMap<>();
    private static final Map<String, CartRenderer<?>> RENDERERS = new HashMap<>();

    private CartClient() {}

    public static void register() {
        PayloadTypeRegistry.playS2C().register(CartSyncPayload.TYPE, CartSyncPayload.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(CartSyncPayload.TYPE, (payload, context) ->
                context.client().execute(() -> read(payload.data())));
        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (type != EntityType.PLAYER) return;
            RENDERERS.put("carreta_grande", new CartRenderer<>(context, "carreta_grande"));
            RENDERERS.put("carreta_chica", new CartRenderer<>(context, "carreta_chica"));
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> CARTS.clear());
    }

    private static void read(String data) {
        CARTS.clear();
        for (String entry : data.split(";")) {
            String[] f = entry.split(",");
            if (f.length == 3) CARTS.put(UUID.fromString(f[0]), new Info(f[1], f[2]));
        }
    }

    public static Info get(UUID uuid) {
        return CARTS.get(uuid);
    }

    public static CartRenderer<?> renderer(String model) {
        return RENDERERS.get(model);
    }
}