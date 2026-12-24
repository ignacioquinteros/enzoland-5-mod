package com.example.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * Mira en tercera persona mientras se apunta. Se dibuja donde va a caer la flecha
 * (recta desde los ojos), no en el centro fijo: asi coincide aunque la camara este sobre el hombro.
 */
public final class AimCrosshair {
    private static final double RANGE = 48.0;
    private static boolean visible;
    private static int x, y;

    private AimCrosshair() {}

    public static void register() {
        WorldRenderEvents.END_MAIN.register(context -> {
            visible = false;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || !mc.player.isUsingItem() || !Weapons.isRanged(mc.player.getUseItem())) return;

            Vec3 target = mc.player.pick(RANGE, 1.0f, false).getLocation();
            Vec3 cam = context.worldState().cameraRenderState.pos;
            Vector4f clip = new Vector4f((float) (target.x - cam.x), (float) (target.y - cam.y),
                    (float) (target.z - cam.z), 1.0f);
            int width = mc.getWindow().getGuiScaledWidth();
            int height = mc.getWindow().getGuiScaledHeight();
            Matrix4f projection = new Matrix4f().perspective(
                    (float) Math.toRadians(mc.options.fov().get()), (float) width / height, 0.05f, 1000f);
            clip.mul(projection.mul(RenderSystem.getModelViewMatrix()));
            if (clip.w() <= 0) return;

            x = Math.round((clip.x() / clip.w() * 0.5f + 0.5f) * width);
            y = Math.round((0.5f - clip.y() / clip.w() * 0.5f) * height);
            visible = true;
        });

        HudRenderCallback.EVENT.register((graphics, delta) -> {
            if (!visible) return;
            int color = 0xFFFFFFFF;
            graphics.fill(x - 4, y, x + 5, y + 1, color);
            graphics.fill(x, y - 4, x + 1, y, color);
            graphics.fill(x, y + 1, x + 1, y + 5, color);
        });
    }
}
