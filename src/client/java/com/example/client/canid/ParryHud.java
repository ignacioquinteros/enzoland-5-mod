package com.example.client.canid;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Los aros de aviso sobre el enemigo: amarillo = parry, rojo = esquivar, doble azul = tocar R dos veces.
 * El aro crece hasta el momento del impacto. El destello marca un parry logrado.
 */
final class ParryHud {

    private record Mark(int x, int y, int size, Identifier texture) {}

    private static final List<Mark> MARKS = new ArrayList<>();

    private ParryHud() {}

    private static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath("enzoland-5-mod", "textures/gui/parry/" + name + ".png");
    }

    static void register() {
        WorldRenderEvents.END_MAIN.register(context -> {
            MARKS.clear();
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) return;
            long now = System.currentTimeMillis();
            var cam = context.worldState().cameraRenderState.pos;
            int width = mc.getWindow().getGuiScaledWidth();
            int height = mc.getWindow().getGuiScaledHeight();
            Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(mc.options.fov().get()),
                    (float) width / height, 0.05f, 1000f).mul(RenderSystem.getModelViewMatrix());

            for (Entity entity : mc.level.entitiesForRendering()) {
                CanidClient.Info info = CanidClient.all().get(entity.getUUID());
                if (info == null || !entity.isAlive()) continue;
                float time = now - info.since();
                String ring = null;
                float impact = 0; // milisegundos desde que empieza el ataque (igual que en el plugin)
                switch (info.animation()) {
                    case "attack_lunge" -> { ring = "gold"; impact = 800; }
                    case "attack_heavy" -> { ring = "red"; impact = 1000; }
                    case "attack_howl" -> { ring = "blue"; impact = 1200; }
                    case "recoil", "stun" -> { if (time < 300) ring = "burst"; }
                    default -> { }
                }
                if (ring == null || (impact > 0 && time > impact)) continue;

                Vector4f clip = new Vector4f((float) (entity.getX() - cam.x), (float) (entity.getY() + 1.3 - cam.y),
                        (float) (entity.getZ() - cam.z), 1f).mul(projection);
                if (clip.w() <= 0.1f) continue;
                int x = Math.round((clip.x() / clip.w() * 0.5f + 0.5f) * width);
                int y = Math.round((0.5f - clip.y() / clip.w() * 0.5f) * height);
                float base = Math.min(height * 0.7f, height * 1.9f / clip.w()); // mas cerca = mas grande
                float grow = ring.equals("burst") ? 0.5f + time / 300f : 0.45f + 0.55f * (time / impact);
                MARKS.add(new Mark(x, y, Math.max(12, Math.round(base * grow)), texture(ring)));
            }
        });

        HudRenderCallback.EVENT.register((graphics, delta) -> {
            for (Mark m : MARKS) {
                graphics.blit(RenderPipelines.GUI_TEXTURED, m.texture(), m.x() - m.size() / 2, m.y() - m.size() / 2,
                        0f, 0f, m.size(), m.size(), m.size(), m.size());
            }
        });
    }
}