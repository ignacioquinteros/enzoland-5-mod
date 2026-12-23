package com.example.client.gui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;
import com.example.client.Enzoland5MODClient;

import java.util.List;

public class CodexScreen extends Screen {

    private static final String NS = "enzoland-5-mod";
    private static Identifier tex(String n) { return Identifier.fromNamespaceAndPath(NS, "textures/gui/bestiary/" + n + ".png"); }
    private static final Identifier BOOK = tex("book");
    private static final Identifier ROW_ICON = tex("row_icon");
    private static final Identifier ROW_ICON_NEW = tex("row_icon_new");
    private static final Identifier ROW_DIVIDER = tex("row_divider");
    private static final Identifier ROW_SELECTED = tex("row_selected");

    private static final int BOOK_W = 200, BOOK_H = 150;
    private static final int SIDEBAR_UNITS = 42; // ancho reservado a la izquierda, en unidades "de libro"
    private static final int LIST_X = 21, LIST_TOP = 30, ROW_STEP = 10, VISIBLE_ROWS = 8, MAX_BAR_SLOT = 3;
    private static final int TEXT_X = 29, TEXT_MAX_W = 55;
    private static final int HDR_L_X = 21, HDR_L_W = 72, HDR_R_X = 99, HDR_R_W = 74, HDR_TEXT_Y = 22;
    private static final int DESC_X = 106, DESC_Y = 82, DESC_W = 62, DESC_H = 41;
    private static final int BAR_X = 171, BAR_W = 2, LINE_H = 9;
    private static final int BTN_H = 14;
    private static final int SIDEBAR_GAP_UNITS = 6;  // espacio entre el texto y el libro
    private static final int SIDEBAR_PAD_UNITS = 3;  // margen del resaltado alrededor del texto
    private static final int TOP_MARGIN_UNITS = 20; // reservado arriba del libro para las 2 lineas de progreso

    private static final float SMALL_TEXT_FACTOR = 0.4f;

    private static final int C_WHITE = 0xFFFFFFFF, C_LIGHT = 0xFFE6E6E6, C_INK = 0xFF2B2A28,
            C_GRAY = 0xFF8F8169, C_TRACK = 0xFFAA987A, C_THUMB = 0xFF2B2A28, C_GOLD = 0xFFE8CF4A;
    private static final int C_BTN = 0xFFCFC7B8, C_BTN_OFF = 0xFF6E6656, C_BTN_SEL_BG = 0x66FFFFFF;

    private CodexCategory selectedCategory = CodexCategory.values()[0];
    private int selected = 0, descScroll = 0;
    private boolean draggingBar = false;
    private int scale = 4, bookX, bookY, sidebarX0;
    private int textPx = 2;

    private static final int SIDEBAR_STEP_UNITS = 12;
    private int buttonTop(int index) { return HDR_TEXT_Y + index * SIDEBAR_STEP_UNITS; }

    public CodexScreen() { super(Component.literal("Codice")); }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    protected void init() {
        super.init();
        scale = Math.max(1, Math.min(
                (int) (width * 0.96) / (BOOK_W + SIDEBAR_UNITS),
                (int) (height * 0.96) / BOOK_H));
        int totalW = (BOOK_W + SIDEBAR_UNITS) * scale;
        sidebarX0 = (width - totalW) / 2;
        bookY = (height - BOOK_H * scale) / 2;
        int minBookY = TOP_MARGIN_UNITS * scale; // deja lugar arriba para el progreso, sin achicar el libro
        if (bookY < minBookY) bookY = minBookY;
        bookX = sidebarX0 + SIDEBAR_UNITS * scale;
        textPx = Math.max(1, Math.round(scale * SMALL_TEXT_FACTOR));
    }

    // ---------------------------------------------------------------- dibujo (relativo al libro)
    private void sprite(GuiGraphics g, Identifier t, int bx, int by, int w, int h) {
        int x = bookX + bx * scale, y = bookY + by * scale;
        g.blit(t, x, y, x + w * scale, y + h * scale, 0f, 1f, 0f, 1f);
    }

    private void text(GuiGraphics g, String s, int bx, int by, int color) {
        g.pose().pushMatrix();
        g.pose().translate(bookX + bx * scale, bookY + by * scale);
        g.pose().scale(scale, scale);
        g.drawString(this.font, s, 0, 0, color, false);
        g.pose().popMatrix();
    }

    private void textCentered(GuiGraphics g, String s, int bx, int bw, int by, int color) {
        int rawWidth = font.width(s);
        int availablePx = (bw - 4) * scale;
        float useScale = scale;
        if (rawWidth * useScale > availablePx) {
            useScale = Math.max(availablePx / (float) rawWidth, scale * 0.4f);
        }
        String toDraw = s;
        float w = rawWidth * useScale;
        if (w > availablePx) {
            int maxUnits = (int) (availablePx / useScale);
            toDraw = font.plainSubstrByWidth(s, maxUnits);
            w = font.width(toDraw) * useScale;
        }
        float x = bookX + bx * scale + ((bw * scale) - w) / 2f;
        float y = bookY + by * scale;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(useScale, useScale);
        g.drawString(this.font, toDraw, 0, 0, color, false);
        g.pose().popMatrix();
    }

    private void textSmallRow(GuiGraphics g, String s, int bx, int by, int maxWidthUnits, int color) {
        int rawWidth = font.width(s);
        int availablePx = maxWidthUnits * scale;
        float useScale = textPx;
        if (rawWidth * useScale > availablePx) {
            useScale = Math.max(availablePx / (float) rawWidth, textPx * 0.5f);
        }
        String toDraw = s;
        float w = rawWidth * useScale;
        if (w > availablePx) {
            int maxUnits = (int) (availablePx / useScale);
            toDraw = font.plainSubstrByWidth(s, maxUnits);
            w = font.width(toDraw) * useScale;
        }
        float yOff = (7f * scale - 7f * useScale) / 2f;
        g.pose().pushMatrix();
        g.pose().translate(bookX + bx * scale, bookY + by * scale + yOff);
        g.pose().scale(useScale, useScale);
        g.drawString(this.font, toDraw, 0, 0, color, false);
        g.pose().popMatrix();
    }

    private int smallUnits(int bookUnits) { return bookUnits * scale / textPx; }

    private void fillBook(GuiGraphics g, int bx, int by, int w, int h, int color) {
        int x = bookX + bx * scale, y = bookY + by * scale;
        g.fill(x, y, x + w * scale, y + h * scale, color);
    }

    // ---------------------------------------------------------------- barra lateral

    private void renderSidebar(GuiGraphics g) {
        CodexCategory[] cats = CodexCategory.values();
        int maxLabelUnits = (SIDEBAR_UNITS - SIDEBAR_GAP_UNITS - 4) * scale / textPx;
        int pad = SIDEBAR_PAD_UNITS * scale;
        for (int i = 0; i < cats.length; i++) {
            CodexCategory c = cats[i];
            int top = buttonTop(i);
            int y = bookY + top * scale;
            boolean sel = c == selectedCategory;
            String label = font.plainSubstrByWidth(c.label, maxLabelUnits);
            int labelWpx = font.width(label) * textPx;
            int textEdgeX = bookX - SIDEBAR_GAP_UNITS * scale;
            int textX = textEdgeX - labelWpx;

            if (sel) {
                g.fill(textX - pad, y - pad, textEdgeX + pad, y + BTN_H * scale - pad, C_BTN_SEL_BG);
            }
            int color = !c.implemented ? C_BTN_OFF : (sel ? C_WHITE : C_BTN);
            g.pose().pushMatrix();
            g.pose().translate(textX, y);
            g.pose().scale(textPx, textPx);
            g.drawString(this.font, label, 0, 0, color, false);
            g.pose().popMatrix();
        }
    }

    private boolean clickSidebar(double mx, double my) {
        CodexCategory[] cats = CodexCategory.values();
        int maxLabelUnits = (SIDEBAR_UNITS - SIDEBAR_GAP_UNITS - 4) * scale / textPx;
        int pad = SIDEBAR_PAD_UNITS * scale;
        for (int i = 0; i < cats.length; i++) {
            CodexCategory c = cats[i];
            int top = buttonTop(i);
            int y = bookY + top * scale;
            String label = font.plainSubstrByWidth(c.label, maxLabelUnits);
            int labelWpx = font.width(label) * textPx;
            int textEdgeX = bookX - SIDEBAR_GAP_UNITS * scale;
            int textX = textEdgeX - labelWpx;
            int x0 = textX - pad, x1 = textEdgeX + pad, y0 = y - pad, y1 = y + BTN_H * scale - pad;
            if (mx >= x0 && mx < x1 && my >= y0 && my < y1) {
                if (selectedCategory != c) {
                    selectedCategory = c;
                    selected = 0;
                    descScroll = 0;
                }
                return true;
            }
        }
        return false;
    }
    // ---------------------------------------------------------------- datos de la categoria actual
    private CodexData.Entry current() {
        List<CodexData.Entry> l = CodexData.entries(selectedCategory);
        return l.isEmpty() ? null : l.get(Math.min(selected, l.size() - 1));
    }

    private List<FormattedCharSequence> descLines() {
        CodexData.Entry e = current();
        if (e == null || !CodexData.isUnlocked(selectedCategory, e.id())) return List.of();
        return font.split(Component.literal(e.description()), smallUnits(DESC_W));
    }

    private int visibleUnits() { return smallUnits(DESC_H); }
    private int maxScroll() { return Math.max(0, descLines().size() * LINE_H - visibleUnits()); }
    private int listOffset() { return Math.max(0, selected - MAX_BAR_SLOT); }

    // ---------------------------------------------------------------- render
    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0xC0000000);
        renderSidebar(g);
        sprite(g, BOOK, 0, 0, BOOK_W, BOOK_H);

        textCentered(g, "Codice", HDR_L_X, HDR_L_W, HDR_TEXT_Y, C_WHITE);

        if (!selectedCategory.implemented) {
            renderPlaceholder(g);
            super.render(g, mouseX, mouseY, partialTick);
            return;
        }

        CodexData.Entry cur = current();
        if (cur != null) {
            String title = CodexData.isUnlocked(selectedCategory, cur.id()) ? cur.name() : "???";
            textCentered(g, title, HDR_R_X, HDR_R_W, HDR_TEXT_Y, C_LIGHT);
            if (CodexData.markSeen(selectedCategory, cur.id())) {
                net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                        new com.example.network.CodexSeenPayload(selectedCategory.name(), cur.id()));
            }
        }
        renderCompletion(g);
        renderList(g);
        renderDescription(g, cur);
        super.render(g, mouseX, mouseY, partialTick);
    }

    private void renderPlaceholder(GuiGraphics g) {
        textCentered(g, "Proximamente", HDR_R_X, HDR_R_W, HDR_TEXT_Y, C_LIGHT);
        String msg = "Esta seccion todavia no esta disponible.";
        int y = 60;
        for (FormattedCharSequence l : font.split(Component.literal(msg), smallUnits(60))) {
            g.pose().pushMatrix();
            g.pose().translate(bookX + 40 * scale, bookY + y * scale);
            g.pose().scale(textPx, textPx);
            g.drawString(this.font, l, 0, 0, C_GRAY, false);
            g.pose().popMatrix();
            y += 9;
        }
    }

    private void renderCompletion(GuiGraphics g) {
        int totalAll = CodexData.totalOverallCount();
        int foundAll = CodexData.unlockedOverallCount();
        int pctAll = totalAll == 0 ? 0 : foundAll * 100 / totalAll;
        String line1 = "Progreso total: " + foundAll + "/" + totalAll + " - " + pctAll + "%";

        int total = CodexData.totalCount(selectedCategory);
        int found = CodexData.unlockedCount(selectedCategory);
        int pct = total == 0 ? 0 : found * 100 / total;
        String line2 = found + "/" + total + " - " + pct + "% descubierto";

        int y2 = bookY + 11 * scale - 8 * textPx;
        int y1 = y2 - Math.round(9 * textPx);

        drawCenteredAbs(g, line1, y1, pctAll >= 100 ? C_GOLD : C_WHITE);
        drawCenteredAbs(g, line2, y2, pct >= 100 ? C_GOLD : C_LIGHT);
    }

    private void drawCenteredAbs(GuiGraphics g, String s, int y, int color) {
        int w = font.width(s) * textPx;
        int x = bookX + (BOOK_W * scale - w) / 2;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(textPx, textPx);
        g.drawString(this.font, s, 0, 0, color, false);
        g.pose().popMatrix();
    }

    private void renderList(GuiGraphics g) {
        List<CodexData.Entry> entries = CodexData.entries(selectedCategory);
        int offset = listOffset();
        int barSlot = Math.min(selected, MAX_BAR_SLOT);
        for (int slot = 0; slot < VISIBLE_ROWS; slot++) {
            int top = LIST_TOP + slot * ROW_STEP;
            sprite(g, ROW_DIVIDER, LIST_X, top + 9, 65, 1);
            int idx = offset + slot;
            if (idx >= entries.size()) continue;
            CodexData.Entry e = entries.get(idx);
            boolean sel = slot == barSlot;
            boolean unlocked = CodexData.isUnlocked(selectedCategory, e.id());
            String label = unlocked ? e.name() : "???";
            if (sel) {
                sprite(g, ROW_SELECTED, LIST_X, top + 1, 64, 7);
                textSmallRow(g, label, TEXT_X, top + 1, TEXT_MAX_W, C_WHITE);
            } else {
                boolean isNew = unlocked && CodexData.isNew(selectedCategory, e.id());
                sprite(g, isNew ? ROW_ICON_NEW : ROW_ICON, 22, top + 3, 5, 4);
                if (isNew) renderSparkles(g, top);
                textSmallRow(g, label, TEXT_X, top + 1, TEXT_MAX_W, unlocked ? C_INK : C_GRAY);
            }
        }
    }

    /** Brillitos que aparecen y se apagan alrededor de la coronita dorada de una entrada nueva. */
    private void renderSparkles(GuiGraphics g, int rowTop) {
        long t = System.currentTimeMillis();
        for (int i = 0; i < 4; i++) {
            long period = 900 + i * 170L;
            long shifted = t + i * 313L;
            long cycle = shifted / period;
            float p = (shifted % period) / (float) period;

            float a = 1f - Math.abs(p * 2f - 1f);
            if (a < 0.15f) continue;

            long h = (cycle * 2654435761L + i * 40503L) & 0x7FFFFFFFL;
            int px = 19 + (int) (h % 10);
            int py = rowTop + 1 + (int) ((h / 10) % 8);

            int alpha = (int) (a * 255);
            fillBook(g, px, py, 1, 1, (alpha << 24) | 0xFFE066);
            if (a > 0.6f) {
                int arm = ((alpha / 2) << 24) | 0xFFE066;
                fillBook(g, px - 1, py, 1, 1, arm);
                fillBook(g, px + 1, py, 1, 1, arm);
                fillBook(g, px, py - 1, 1, 1, arm);
                fillBook(g, px, py + 1, 1, 1, arm);
            }
        }
    }

    private void renderDescription(GuiGraphics g, CodexData.Entry e) {
        List<FormattedCharSequence> lines = descLines();
        int max = maxScroll();
        descScroll = Math.max(0, Math.min(descScroll, max));
        int sx = bookX + DESC_X * scale, sy = bookY + DESC_Y * scale;
        g.enableScissor(sx, sy, sx + DESC_W * scale, sy + DESC_H * scale);
        g.pose().pushMatrix();
        g.pose().translate(bookX + DESC_X * scale, bookY + DESC_Y * scale - descScroll * textPx);
        g.pose().scale(textPx, textPx);
        for (int i = 0; i < lines.size(); i++) g.drawString(this.font, lines.get(i), 0, i * LINE_H, C_INK, false);
        g.pose().popMatrix();
        g.disableScissor();

        fillBook(g, BAR_X, DESC_Y, BAR_W, DESC_H, C_TRACK);
        int total = Math.max(1, lines.size() * LINE_H);
        int vis = visibleUnits();
        int thumbH = max == 0 ? DESC_H : Math.max(6, DESC_H * vis / total);
        int thumbY = max == 0 ? 0 : (DESC_H - thumbH) * descScroll / max;
        fillBook(g, BAR_X, DESC_Y + thumbY, BAR_W, thumbH, C_THUMB);
    }

    // ---------------------------------------------------------------- input
    private void move(int delta) {
        int n = CodexData.entries(selectedCategory).size();
        if (n == 0) return;
        int ns = Math.max(0, Math.min(n - 1, selected + delta));
        if (ns != selected) { selected = ns; descScroll = 0; }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int k = event.key();
        if (selectedCategory.implemented) {
            if (k == GLFW.GLFW_KEY_W || k == GLFW.GLFW_KEY_UP) { move(-1); return true; }
            if (k == GLFW.GLFW_KEY_S || k == GLFW.GLFW_KEY_DOWN) { move(1); return true; }
        }
        if (k == GLFW.GLFW_KEY_C) { onClose(); return true; }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (selectedCategory.implemented) {
            double bx = (mouseX - bookX) / scale;
            if (bx >= 100) {
                descScroll = Math.max(0, Math.min(maxScroll(), descScroll - (int) Math.signum(scrollY) * LINE_H));
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (clickSidebar(event.x(), event.y())) return true;
        if (selectedCategory.implemented) {
            double bx = (event.x() - bookX) / scale, by = (event.y() - bookY) / scale;
            if (bx >= BAR_X - 1 && bx <= BAR_X + BAR_W + 1 && by >= DESC_Y && by <= DESC_Y + DESC_H) {
                draggingBar = true;
                scrollFromMouse(by);
                return true;
            }
            if (bx >= LIST_X && bx <= LIST_X + 65 && by >= LIST_TOP && by < LIST_TOP + VISIBLE_ROWS * ROW_STEP) {
                int idx = listOffset() + (int) ((by - LIST_TOP) / ROW_STEP);
                if (idx < CodexData.entries(selectedCategory).size()) { selected = idx; descScroll = 0; return true; }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (draggingBar) { scrollFromMouse((event.y() - bookY) / scale); return true; }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        draggingBar = false;
        return super.mouseReleased(event);
    }

    private void scrollFromMouse(double by) {
        int max = maxScroll();
        double t = (by - DESC_Y) / DESC_H;
        descScroll = (int) Math.round(Math.max(0, Math.min(1, t)) * max);
    }

    @Override
    public void removed() {
        super.removed();
        Enzoland5MODClient.setLocalBookOpen(false);
    }
}