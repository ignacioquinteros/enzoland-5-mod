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

        // 0 a 2.6 s: las particulas se juntan y llenan todo el cuerpo a la vez
        if (age < 52) {
            // nube que converge hacia el rey desde alrededor
            for (int i = 0; i < 8; i++) {
                double angle = random.nextDouble() * Math.PI * 2;
                double radius = 1.8 + random.nextDouble() * 1.2;
                double height = random.nextDouble() * 4.3;
                level.addParticle(ParticleTypes.COPPER_FIRE_FLAME,
                        origin.x + Math.cos(angle) * radius,
                        origin.y + height,
                        origin.z + Math.sin(angle) * radius,
                        -Math.cos(angle) * radius * 0.07, 0.0, -Math.sin(angle) * radius * 0.07);
            }
            // silueta: mas densa en el medio de la aparicion, se apaga al quedar solido
            int count = (int) (26 * Math.sin(Math.PI * age / 52.0));
            for (int i = 0; i < count; i++) {
                level.addParticle(ParticleTypes.COPPER_FIRE_FLAME,
                        origin.x + (random.nextDouble() - 0.5) * 2.2,
                        origin.y + random.nextDouble() * 4.2,
                        origin.z + (random.nextDouble() - 0.5) * 1.2,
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