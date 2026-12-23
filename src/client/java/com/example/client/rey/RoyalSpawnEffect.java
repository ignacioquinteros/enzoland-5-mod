package com.example.client.rey;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/** Particulas verdes que acompanan la animacion "spawn" del rey (4 s). */
public final class RoyalSpawnEffect {
    private static final int DURATION = 80; // ticks
    private static Vec3 origin;
    private static int age;

    private RoyalSpawnEffect() {}

    /** Llamar una sola vez desde el onInitializeClient. */
    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(RoyalSpawnEffect::tick);
    }

    /** Llamar en el mismo momento en que arranca la animacion. feet = posicion de los pies. */
    public static void start(Vec3 feet) {
        origin = feet;
        age = 0;
    }

    private static void tick(Minecraft client) {
        if (origin == null || client.isPaused()) return;
        ClientLevel level = client.level;
        if (level == null || age >= DURATION) {
            origin = null;
            return;
        }
        RandomSource random = level.getRandom();

        // 0 a 2.6 s: dos espirales suben junto con el cuerpo
        if (age < 52) {
            double height = Math.min(4.3, age / 44.0 * 4.3);
            for (int arm = 0; arm < 2; arm++) {
                for (int i = 0; i < 3; i++) {
                    double angle = age * 0.45 + arm * Math.PI + i * 0.15;
                    double radius = 1.5 - 0.5 * (height / 4.3);
                    level.addParticle(ParticleTypes.COPPER_FIRE_FLAME,
                            origin.x + Math.cos(angle) * radius,
                            origin.y + height + i * 0.08,
                            origin.z + Math.sin(angle) * radius,
                            0.0, 0.02, 0.0);
                }
            }
            // relleno dentro de la silueta
            for (int i = 0; i < 8; i++) {
                level.addParticle(ParticleTypes.COPPER_FIRE_FLAME,
                        origin.x + (random.nextDouble() - 0.5) * 1.6,
                        origin.y + random.nextDouble() * height,
                        origin.z + (random.nextDouble() - 0.5) * 1.0,
                        0.0, 0.01, 0.0);
            }
        }

        // 3.0 s: estallido cuando abre los brazos
        if (age == 60) {
            for (int i = 0; i < 90; i++) {
                double angle = i / 90.0 * Math.PI * 2;
                double speed = 0.18 + random.nextDouble() * 0.08;
                level.addParticle(ParticleTypes.COPPER_FIRE_FLAME,
                        origin.x, origin.y + 0.2 + random.nextDouble() * 2.8, origin.z,
                        Math.cos(angle) * speed, 0.01, Math.sin(angle) * speed);
            }
        }
        age++;
    }
}
