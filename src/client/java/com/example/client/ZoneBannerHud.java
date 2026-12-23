package com.example.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

public final class ZoneBannerHud {

    private enum Type { DISCOVERY, ENTER }

    private static Type type = null;
    private static String line1, line2;
    private static long startTime;

    private static final long DISCOVERY_LINE1_FADE = 300;
    private static final long DISCOVERY_LINE2_DELAY = 250;
    private static final long DISCOVERY_LINE2_REVEAL = 1400; // maquina de escribir, mas lenta
    private static final long DISCOVERY_HOLD = 4000;
    private static final long DISCOVERY_FADE_OUT = 600;

    private static final long ENTER_FADE_IN = 250;
    private static final long ENTER_HOLD = 2500;
    private static final long ENTER_FADE_OUT = 500;

    private ZoneBannerHud() {}

    public static void showDiscovery(String title, String zoneName) {
        type = Type.DISCOVERY;
        line1 = title;
        line2 = zoneName;
        startTime = System.currentTimeMillis();
    }

    public static void showEnter(String zoneName) {
        type = Type.ENTER;
        line1 = zoneName;
        startTime = System.currentTimeMillis();
    }

    public static void render(GuiGraphics g) {
        if (type == null) return;
        long elapsed = System.currentTimeMillis() - startTime;
        Font font = Minecraft.getInstance().font;
        int screenW = Minecraft.getInstance().getWindow().getGuiScaledWidth();
        int screenH = Minecraft.getInstance().getWindow().getGuiScaledHeight();
        int cy = screenH / 4;

        if (type == Type.DISCOVERY) {
            long totalLife = DISCOVERY_LINE2_DELAY + DISCOVERY_LINE2_REVEAL + DISCOVERY_HOLD + DISCOVERY_FADE_OUT;
            if (elapsed > totalLife) { type = null; return; }

            long fadeOutStart = totalLife - DISCOVERY_FADE_OUT;
            int alpha1 = fadeAlpha(elapsed, 0, DISCOVERY_LINE1_FADE, fadeOutStart, DISCOVERY_FADE_OUT);
            drawPlain(g, font, line1, screenW / 2, cy, 1.6f, (alpha1 << 24) | 0xFFFFFF);

            long line2Elapsed = elapsed - DISCOVERY_LINE2_DELAY;
            if (line2Elapsed >= 0) {
                int alpha2 = fadeAlpha(elapsed, 0, 0, fadeOutStart, DISCOVERY_FADE_OUT);
                float revealFrac = Math.min(1f, line2Elapsed / (float) DISCOVERY_LINE2_REVEAL);
                int visibleChars = Math.round(line2.length() * revealFrac);
                drawZoneName(g, font, line2.substring(0, visibleChars), line2, screenW / 2, cy + 22, 2.4f, (alpha2 << 24) | 0xFFFFFF);
            }
        } else {
            long totalLife = ENTER_FADE_IN + ENTER_HOLD + ENTER_FADE_OUT;
            if (elapsed > totalLife) { type = null; return; }
            long fadeOutStart = totalLife - ENTER_FADE_OUT;
            int alpha = fadeAlpha(elapsed, 0, ENTER_FADE_IN, fadeOutStart, ENTER_FADE_OUT);
            drawZoneName(g, font, line1, line1, screenW / 2, cy, 2.2f, (alpha << 24) | 0xFFFFFF);
        }
    }

    private static int fadeAlpha(long elapsed, long fadeInStart, long fadeInDur, long fadeOutStart, long fadeOutDur) {
        if (elapsed < fadeInStart) return 0;
        if (fadeInDur > 0 && elapsed < fadeInStart + fadeInDur) {
            return Math.round(255 * ((elapsed - fadeInStart) / (float) fadeInDur));
        }
        if (elapsed < fadeOutStart) return 255;
        if (elapsed < fadeOutStart + fadeOutDur) {
            return Math.round(255 * (1f - (elapsed - fadeOutStart) / (float) fadeOutDur));
        }
        return 0;
    }

    /** Texto plano, sin negrita ni subrayado (para "Zona descubierta"). */
    private static void drawPlain(GuiGraphics g, Font font, String text, int cx, int y, float scale, int color) {
        int w = font.width(text);
        g.pose().pushMatrix();
        g.pose().translate(cx - (w * scale) / 2f, y);
        g.pose().scale(scale, scale);
        g.drawString(font, text, 0, 0, color, true);
        g.pose().popMatrix();
    }

    /**
     * El NOMBRE de la zona: negrita + subrayado. Se centra segun el ancho del texto COMPLETO
     * (fullText), pero dibuja solo la parte ya revelada (visible), para que no se recentre
     * letra a letra durante la animacion.
     */
    private static void drawZoneName(GuiGraphics g, Font font, String visible, String fullText, int cx, int y, float scale, int color) {
        Component fullStyled = Component.literal(fullText).withStyle(ChatFormatting.BOLD, ChatFormatting.UNDERLINE);
        int fullW = font.width(fullStyled);

        Component visibleStyled = Component.literal(visible).withStyle(ChatFormatting.BOLD, ChatFormatting.UNDERLINE);
        g.pose().pushMatrix();
        g.pose().translate(cx - (fullW * scale) / 2f, y);
        g.pose().scale(scale, scale);
        g.drawString(font, visibleStyled, 0, 0, color, true);
        g.pose().popMatrix();
    }
}