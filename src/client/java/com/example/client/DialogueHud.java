package com.example.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.List;

/** Subtitulos de dialogo: panel oscuro abajo al centro, nombre de quien habla y texto con efecto maquina de escribir. */
public final class DialogueHud {

    private static final int MAX_PANEL_WIDTH = 420;
    private static final int PADDING = 8;
    private static final int LINE_HEIGHT = 10;
    private static final int BOTTOM_MARGIN = 70;
    private static final long FADE_IN_MS = 150;
    private static final long FADE_OUT_MS = 250;
    private static final long MAX_MS_PER_CHAR = 28;

    private static final int COLOR_SPEAKER = 0xFFD27F;
    private static final int COLOR_TEXT = 0xFFFFFF;

    private static String speaker = "";
    private static String fullText = "";
    private static long panelShownAtMs = 0;   // cuando aparecio el panel (para el fundido de entrada)
    private static long textShownAtMs = 0;    // cuando empezo la linea actual (para la maquina de escribir)
    private static long hiddenAtMs = 0;
    private static long msPerChar = MAX_MS_PER_CHAR;
    private static boolean visible = false;

    private DialogueHud() {}

    public static void show(String newSpeaker, String text, int durationTicks) {
        if (text == null || text.isEmpty() || durationTicks <= 0) {
            hide();
            return;
        }
        long now = System.currentTimeMillis();
        if (!visible) panelShownAtMs = now;
        speaker = newSpeaker == null ? "" : newSpeaker;
        fullText = text;
        textShownAtMs = now;
        visible = true;
        hiddenAtMs = 0;

        // La maquina de escribir tiene que terminar con margen antes de que acabe la linea.
        long durationMs = durationTicks * 50L;
        msPerChar = Math.max(5L, Math.min(MAX_MS_PER_CHAR, (long) (durationMs * 0.7 / Math.max(1, text.length()))));
    }

    public static void hide() {
        if (!visible) return;
        visible = false;
        hiddenAtMs = System.currentTimeMillis();
    }

    /** Corte inmediato, sin fundido (por ejemplo al desconectarse). */
    public static void reset() {
        visible = false;
        hiddenAtMs = 0;
    }

    /** True mientras hay un dialogo en curso: el cliente bloquea dash, parry, ataques y la tecla F. */
    public static boolean isActive() { return visible; }

    public static void render(GuiGraphics g) {
        long now = System.currentTimeMillis();
        float alpha;
        if (visible) alpha = Math.min(1f, (now - panelShownAtMs) / (float) FADE_IN_MS);
        else if (hiddenAtMs > 0) alpha = 1f - (now - hiddenAtMs) / (float) FADE_OUT_MS;
        else return;
        int a = (int) (alpha * 255);
        if (a < 8) return; // por debajo de esto Minecraft lo trata como totalmente opaco

        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int screenW = mc.getWindow().getGuiScaledWidth();
        int screenH = mc.getWindow().getGuiScaledHeight();

        int panelW = Math.min(MAX_PANEL_WIDTH, (int) (screenW * 0.7));
        List<String> lines = wrap(font, fullText, panelW - PADDING * 2);
        boolean hasSpeaker = !speaker.isEmpty();
        int speakerBlock = hasSpeaker ? LINE_HEIGHT + 4 : 0;
        int panelH = PADDING * 2 + speakerBlock + lines.size() * LINE_HEIGHT;

        int x0 = (screenW - panelW) / 2;
        int y1 = screenH - BOTTOM_MARGIN;
        int y0 = y1 - panelH;

        g.fill(x0, y0, x0 + panelW, y1, (int) (0xB0 * alpha) << 24);
        g.fill(x0, y0, x0 + panelW, y0 + 1, withAlpha(COLOR_SPEAKER, a));

        if (hasSpeaker) {
            g.drawString(font, speaker, x0 + PADDING, y0 + PADDING, withAlpha(COLOR_SPEAKER, a), true);
        }

        int remaining = visible ? (int) ((now - textShownAtMs) / msPerChar) + 1 : Integer.MAX_VALUE;
        int ty = y0 + PADDING + speakerBlock;
        for (String line : lines) {
            if (remaining <= 0) break;
            String part = line.length() <= remaining ? line : line.substring(0, remaining);
            g.drawString(font, part, x0 + PADDING, ty, withAlpha(COLOR_TEXT, a), true);
            if (remaining != Integer.MAX_VALUE) remaining -= line.length() + 1;
            ty += LINE_HEIGHT;
        }
    }

    private static int withAlpha(int rgb, int a) {
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    private static List<String> wrap(Font font, String text, int maxWidth) {
        List<String> lines = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String word : text.split(" ")) {
            String candidate = current.length() == 0 ? word : current + " " + word;
            if (font.width(candidate) > maxWidth && current.length() > 0) {
                lines.add(current.toString());
                current = new StringBuilder(word);
            } else {
                current = new StringBuilder(candidate);
            }
        }
        if (current.length() > 0) lines.add(current.toString());
        return lines;
    }
}