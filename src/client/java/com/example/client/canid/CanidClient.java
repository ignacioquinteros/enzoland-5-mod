package com.example.client.canid;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.world.entity.EntityType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class CanidClient {

    public record Info(int level, String animation, long since) {}

    private static final Map<UUID, Info> CANIDS = new HashMap<>();
    private static final Map<Integer, CanidRenderer<?>> RENDERERS = new HashMap<>();

    private CanidClient() {}

    public static void register() {
        PayloadTypeRegistry.playS2C().register(CanidSyncPayload.TYPE, CanidSyncPayload.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(CanidSyncPayload.TYPE, (payload, context) ->
                context.client().execute(() -> read(payload.data())));
        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (type != EntityType.PLAYER) return;
            for (int level = 1; level <= 3; level++) RENDERERS.put(level, new CanidRenderer<>(context, level));
        });
        ParryHud.register();
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> CANIDS.clear());
    }

    private static void read(String data) {
        // Los que ya no vienen murieron: se conservan para que la caida se vea con el modelo y no como husk
        for (String entry : data.split(";")) {
            String[] f = entry.split(",");
            if (f.length != 3) continue;
            UUID id = UUID.fromString(f[0]);
            Info old = CANIDS.get(id);
            long since = old != null && old.animation().equals(f[2]) ? old.since() : System.currentTimeMillis();
            CANIDS.put(id, new Info(Integer.parseInt(f[1]), f[2], since));
        }
    }

    public static Map<UUID, Info> all() {
        return CANIDS;
    }

    public static Info get(UUID uuid) {
        return CANIDS.get(uuid);
    }

    public static CanidRenderer<?> renderer(int level) {
        return RENDERERS.get(level);
    }
}