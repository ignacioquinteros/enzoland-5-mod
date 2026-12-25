package com.example.client;

import com.example.client.mixin.SingleQuadParticleAccessor;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** El barrido de la espada de Minecraft, inclinado segun la direccion de cada golpe. */
final class SwingTrails {

    private static final float SIZE = 1.3f; // tamano del barrido

    /** {momento (0 a 1), posicion x, y, z, direccion x, y, z} respecto de los pies del jugador. */
    private static final Map<String, float[]> SWINGS = Map.ofEntries(
            Map.entry("attack_sword_1", new float[]{0.433f, -0.223f, 1.525f, -0.795f, -0.529f, 0.067f, 0.005f}),
            Map.entry("attack_sword_2", new float[]{0.567f, 0.288f, 1.595f, -1.029f, 0.585f, 0.002f, -0.012f}),
            Map.entry("attack_sword_3", new float[]{0.633f, 0.99f, 1.297f, -1.369f, 1.521f, 0.202f, 0.279f}),
            Map.entry("attack_axe_1", new float[]{0.55f, -0.72f, 1.19f, -1.305f, -1.155f, -2.054f, -0.052f}),
            Map.entry("attack_axe_2", new float[]{0.417f, -0.718f, 1.141f, -1.358f, 1.277f, 0.5f, -1.232f}),
            Map.entry("attack_axe_3", new float[]{0.483f, 0.558f, 2.673f, -0.867f, -0.378f, -1.45f, -2.925f}),
            Map.entry("attack_spear_2", new float[]{0.4f, -0.426f, 1.175f, -1.491f, 1.365f, 0.105f, -0.764f}),
            Map.entry("attack_mace_1", new float[]{0.483f, 0.748f, 1.952f, -0.064f, 0.056f, 0.591f, -1.747f}),
            Map.entry("attack_mace_2", new float[]{0.4f, 0.658f, 1.947f, -0.061f, -0.053f, 0.009f, 0.57f}),
            Map.entry("attack_mace_3", new float[]{0.567f, 0.418f, 2.084f, -0.658f, 0.011f, -0.428f, -2.097f}));

    private record Pending(float[] data, float speed, long start) {}

    private static final Map<UUID, Pending> pending = new HashMap<>();

    private SwingTrails() {}

    static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(SwingTrails::tick);
    }

    static void start(UUID uuid, String animation, float speed) {
        float[] data = SWINGS.get(animation);
        if (data == null) pending.remove(uuid);
        else pending.put(uuid, new Pending(data, speed, System.currentTimeMillis()));
    }

    private static void tick(Minecraft client) {
        ClientLevel level = client.level;
        if (level == null) {
            pending.clear();
            return;
        }
        long now = System.currentTimeMillis();
        pending.entrySet().removeIf(entry -> {
            Pending swing = entry.getValue();
            if ((now - swing.start()) / 1000f * swing.speed() < swing.data()[0]) return false;
            Player player = level.getPlayerByUUID(entry.getKey());
            if (player != null) sweep(client, player, swing.data());
            return true;
        });
    }

    private static void sweep(Minecraft client, Player player, float[] d) {
        double yaw = Math.toRadians(player.yBodyRot);
        Vec3 forward = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
        Vec3 point = player.position().add(right.scale(d[1])).add(forward.scale(-d[3])).add(0, d[2], 0);
        Vec3 direction = right.scale(d[4]).add(forward.scale(-d[6])).add(0, d[5], 0);

        Particle particle = client.particleEngine.createParticle(ParticleTypes.SWEEP_ATTACK,
                point.x, point.y, point.z, 0, 0, 0);
        if (!(particle instanceof SingleQuadParticle quad)) return;
        quad.scale(SIZE);

        // Angulo del golpe tal como se ve desde la camara
        Camera camera = client.gameRenderer.getMainCamera();
        Vector3f camRight = camera.rotation().transform(new Vector3f(1, 0, 0));
        Vector3f camUp = camera.rotation().transform(new Vector3f(0, 1, 0));
        Vector3f dir = new Vector3f((float) direction.x, (float) direction.y, (float) direction.z);
        float roll = (float) Math.atan2(dir.dot(camUp), dir.dot(camRight));
        if (roll > Math.PI / 2) roll -= (float) Math.PI;      // que nunca quede patas arriba
        if (roll < -Math.PI / 2) roll += (float) Math.PI;

        SingleQuadParticleAccessor accessor = (SingleQuadParticleAccessor) quad;
        accessor.enzoland5$setRoll(roll);
        accessor.enzoland5$setOldRoll(roll);
    }
}