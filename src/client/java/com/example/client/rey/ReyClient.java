package com.example.client.rey;

import com.example.client.NpcClientState;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class ReyClient {
    private static final String NPC_ID = "rey";
    private static final long SPAWN_MS = 4000;
    private static final long FADE_START_MS = 500;
    private static final long FADE_END_MS = 2400;

    private record Pose(String name, long since) {}

    private static final Map<UUID, Pose> POSES = new HashMap<>();
    private static ReyRenderer<?> renderer;

    private ReyClient() {}

    public static void register() {
        // Unico momento en que Fabric nos da el contexto para crear renderers (se repite al recargar recursos).
        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((type, entityRenderer, helper, context) -> {
            if (type == EntityType.PLAYER) renderer = new ReyRenderer<>(context);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> POSES.clear());
        RoyalSpawnEffect.register();
    }

    public static boolean isRey(Entity entity) {
        NpcClientState.Npc npc = NpcClientState.get(entity.getUUID());
        return npc != null && NPC_ID.equals(npc.id);
    }

    public static ReyRenderer<?> renderer() {
        return renderer;
    }

    /** pose: stand, walk, sit, sit_trone o spawn. */
    public static void setPose(UUID uuid, String pose) {
        POSES.put(uuid, new Pose(pose, System.currentTimeMillis()));
        Minecraft mc = Minecraft.getInstance();
        if (!pose.equals("spawn") || mc.level == null) return;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity.getUUID().equals(uuid)) {
                RoyalSpawnEffect.start(entity.position());
                return;
            }
        }
    }

    /** 0 = invisible, 1 = solido. Solo cambia durante el spawn. */
    static float spawnAlpha(UUID uuid) {
        Pose pose = POSES.get(uuid);
        if (pose == null || !pose.name().equals("spawn")) return 1f;
        float t = (System.currentTimeMillis() - pose.since() - FADE_START_MS) / (float) (FADE_END_MS - FADE_START_MS);
        return Math.max(0f, Math.min(1f, t));
    }

    static String poseOf(UUID uuid) {
        Pose pose = POSES.get(uuid);
        if (pose == null) return "stand";
        if (pose.name().equals("spawn") && System.currentTimeMillis() - pose.since() > SPAWN_MS) return "stand";
        return pose.name();
    }
}
 