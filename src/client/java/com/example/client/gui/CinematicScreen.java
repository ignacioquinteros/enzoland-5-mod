package com.example.client.gui;

import com.example.client.CinematicPlayer;
import com.example.client.DialogueHud;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Pantalla transparente que se abre durante una cinematica: bloquea los controles del jugador y dibuja
 * las barras de cine, los subtitulos y el fundido a negro. ESC salta la escena (por ahora, para todos).
 */
public class CinematicScreen extends Screen {

    private static final float BAR_FRACTION = 0.12f;      // alto de cada barra, como fraccion de la pantalla
    private static final double BAR_SLIDE_SECONDS = 0.6;  // tiempo que tardan las barras en entrar y salir

    public CinematicScreen() {
        super(Component.literal("Cinematica"));
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public boolean shouldCloseOnEsc() { return false; }

    /** Sin fondo: no se desenfoca ni se oscurece el mundo detras de la cinematica. */
    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (event.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
            CinematicPlayer.stop();
        }
        return true; // el resto de las teclas se absorben: nada se maneja durante la escena
    }

    private static double smooth(double u) { return u * u * (3 - 2 * u); }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (!CinematicPlayer.isActive()) return;
        renderOverlay(g, width, height, CinematicPlayer.showBars());
    }

    /** Barras, subtitulos y fundido. Tambien lo usa el editor para previsualizar la escena. */
    public static void renderOverlay(GuiGraphics g, int width, int height, boolean bars) {
        if (bars) {
            double t = CinematicPlayer.timeSeconds();
            double remaining = CinematicPlayer.duration() - t;
            double slideIn = smooth(Math.max(0.0, Math.min(1.0, t / BAR_SLIDE_SECONDS)));
            double slideOut = smooth(Math.max(0.0, Math.min(1.0, remaining / BAR_SLIDE_SECONDS)));
            int barHeight = (int) (height * BAR_FRACTION * slideIn * slideOut);
            if (barHeight > 0) {
                g.fill(0, 0, width, barHeight, 0xFF000000);
                g.fill(0, height - barHeight, width, height, 0xFF000000);
            }
        }

        int flash = CinematicPlayer.flashArgb();
        if ((flash >>> 24) != 0) g.fill(0, 0, width, height, flash); // destello de los efectos

        DialogueHud.render(g); // los subtitulos de la escena

        int alpha = (int) (Math.max(0f, Math.min(1f, CinematicPlayer.cameraFade())) * 255);
        if (alpha >= 8) {
            g.fill(0, 0, width, height, alpha << 24); // fundido a negro, por encima de todo
        }
    }
}