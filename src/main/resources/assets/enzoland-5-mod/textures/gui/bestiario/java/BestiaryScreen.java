package com.example.client.gui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier; // <- en 1.21.11 ResourceLocation pasó a llamarse Identifier
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.util.List;

public class BestiaryScreen extends Screen {

    // ====== Texturas (ver assets/.../textures/gui/bestiary/) ======
    private static final String NS = "enzoland-5-mod";
    private static Identifier tex(String n) { return Identifier.fromNamespaceAndPath(NS, "textures/gui/bestiary/" + n + ".png"); }
    private static final Identifier BOOK = tex("book");               // 200x150, hojas vacias
    private static final Identifier ROW_ICON = tex("row_icon");       // 5x4
    private static final Identifier ROW_DIVIDER = tex("row_divider"); // 65x1
    private static final Identifier ROW_SELECTED = tex("row_selected"); // 64x7 (barra negra + icono blanco)

    // ====== Coordenadas dentro del libro (pixeles de textura 200x150) ======
    private static final int BOOK_W = 200, BOOK_H = 150;
    private static final int LIST_X = 21;            // borde izq. de filas/divisores
    private static final int LIST_TOP = 30;          // y del slot 0
    private static final int ROW_STEP = 10;
    private static final int VISIBLE_ROWS = 8;
    private static final int MAX_BAR_SLOT = 3;       // la barra de seleccion llega hasta la 4ta fila
    private static final int TEXT_X = 29;            // texto de la fila (despues del icono)
    private static final int TEXT_MAX_W = 55;

    private static final int HDR_L_X = 21, HDR_L_W = 72;   // franja izquierda (x 21..92)
    private static final int HDR_R_X = 99, HDR_R_W = 74;   // franja derecha (x 99..172)
    private static final int HDR_TEXT_Y = 22;              // franja y 21..29

    private static final int ART_X = 104, ART_Y = 30, ART_W = 68, ART_H = 48;  // hueco para el dibujo (sobre la linea y=79)
    private static final int DESC_X = 106, DESC_Y = 82, DESC_W = 62, DESC_H = 41; // texto descriptivo
    private static final int BAR_X = 171, BAR_W = 2;                               // barrita lateral
    private static final int LINE_H = 9;

    // ====== Colores (ARGB) ======
    private static final int C_WHITE = 0xFFFFFFFF;
    private static final int C_LIGHT = 0xFFE6E6E6;
    private static final int C_INK = 0xFF2B2A28;      // texto oscuro sobre papel
    private static final int C_GRAY = 0xFF8F8169;     // "???" / bloqueado
    private static final int C_TRACK = 0xFFAA987A;
    private static final int C_THUMB = 0xFF2B2A28;

    // ====== Estado ======
    private int selected = 0;
    private int descScroll = 0;
    private boolean draggingBar = false;
    private int scale = 4, bookX, bookY;

    public BestiaryScreen() { super(Component.literal("Bestiario")); }

    @Override public boolean isPauseScreen() { return false; }

    // ---------------------------------------------------------------- layout
    @Override
    protected void init() {
        scale = Math.max(1, Math.min((int) (width * 0.92) / BOOK_W, (int) (height * 0.92) / BOOK_H));
        bookX = (width - BOOK_W * scale) / 2;
        bookY = (height - BOOK_H * scale) / 2;
    }

    // ---------------------------------------------------------------- helpers
    private void sprite(GuiGraphics g, Identifier t, int bx, int by, int w, int h) {
        int x = bookX + bx * scale, y = bookY + by * scale;
        g.blit(t, x, y, x + w * scale, y + h * scale, 0.0f, 1.0f, 0.0f, 1.0f);
    }

    /** Dibuja texto en coordenadas del libro (1 unidad = 1 pixel de textura). */
    private void text(GuiGraphics g, String s, int bx, int by, int color) {
        g.pose().pushMatrix();
        g.pose().translate(bookX + bx * scale, bookY + by * scale);
        g.pose().scale(scale, scale);
        g.drawString(this.font, s, 0, 0, color, false);
        g.pose().popMatrix();
    }

    private void textCentered(GuiGraphics g, String s, int bx, int bw, int by, int color) {
        String t = font.plainSubstrByWidth(s, bw - 4);
        text(g, t, bx + (bw - font.width(t)) / 2, by, color);
    }

    private BestiaryData.Entry current() {
        List<BestiaryData.Entry> l = BestiaryData.entries();
        return l.isEmpty() ? null : l.get(selected);
    }

    private List<FormattedCharSequence> descLines() {
        BestiaryData.Entry e = current();
        if (e == null || !BestiaryData.isUnlocked(e.id())) return List.of();
        return font.split(Component.literal(e.description()), DESC_W);
    }

    private int maxScroll() { return Math.max(0, descLines().size() * LINE_H - DESC_H); }

    private int listOffset() { return Math.max(0, selected - MAX_BAR_SLOT); }

    // ---------------------------------------------------------------- render
    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0xB4000000);
        sprite(g, BOOK, 0, 0, BOOK_W, BOOK_H);

        textCentered(g, "Bestiario", HDR_L_X, HDR_L_W, HDR_TEXT_Y, C_WHITE);
        BestiaryData.Entry cur = current();
        if (cur != null) {
            String title = BestiaryData.isUnlocked(cur.id()) ? cur.name() : "???";
            textCentered(g, title, HDR_R_X, HDR_R_W, HDR_TEXT_Y, C_LIGHT);
        }

        renderList(g);
        renderCreatureArt(g, cur);
        renderDescription(g, cur);
    }

    private void renderList(GuiGraphics g) {
        List<BestiaryData.Entry> entries = BestiaryData.entries();
        int offset = listOffset();
        int barSlot = Math.min(selected, MAX_BAR_SLOT);

        for (int slot = 0; slot < VISIBLE_ROWS; slot++) {
            int top = LIST_TOP + slot * ROW_STEP;
            sprite(g, ROW_DIVIDER, LIST_X, top + 9, 65, 1);

            int idx = offset + slot;
            if (idx >= entries.size()) continue;
            BestiaryData.Entry e = entries.get(idx);
            boolean sel = slot == barSlot;
            boolean unlocked = BestiaryData.isUnlocked(e.id());
            String label = font.plainSubstrByWidth(unlocked ? e.name() : "???", TEXT_MAX_W);

            if (sel) {
                sprite(g, ROW_SELECTED, LIST_X, top + 1, 64, 7);
                text(g, label, TEXT_X, top + 1, C_WHITE);
            } else {
                sprite(g, ROW_ICON, 22, top + 3, 5, 4);
                text(g, label, TEXT_X, top + 1, unlocked ? C_INK : C_GRAY);
            }
        }
    }

    /** HUECO RESERVADO para los dibujos de las criaturas (cuando existan). */
    private void renderCreatureArt(GuiGraphics g, BestiaryData.Entry e) {
        // TODO: dibujar la textura de la criatura en (ART_X, ART_Y, ART_W x ART_H) via sprite(...)
    }

    private void renderDescription(GuiGraphics g, BestiaryData.Entry e) {
        List<FormattedCharSequence> lines = descLines();
        int max = maxScroll();
        descScroll = Math.max(0, Math.min(descScroll, max));

        // texto recortado al area (scissor en coordenadas de GUI, fuera de la matriz escalada)
        int sx = bookX + DESC_X * scale, sy = bookY + DESC_Y * scale;
        g.enableScissor(sx, sy, sx + DESC_W * scale, sy + DESC_H * scale);
        g.pose().pushMatrix();
        g.pose().translate(bookX + DESC_X * scale, bookY + (DESC_Y - descScroll) * scale);
        g.pose().scale(scale, scale);
        for (int i = 0; i < lines.size(); i++) {
            g.drawString(this.font, lines.get(i), 0, i * LINE_H, C_INK, false);
        }
        g.pose().popMatrix();
        g.disableScissor();

        // barrita lateral
        fillBook(g, BAR_X, DESC_Y, BAR_W, DESC_H, C_TRACK);
        int total = Math.max(1, lines.size() * LINE_H);
        int thumbH = max == 0 ? DESC_H : Math.max(6, DESC_H * DESC_H / total);
        int thumbY = max == 0 ? 0 : (DESC_H - thumbH) * descScroll / max;
        fillBook(g, BAR_X, DESC_Y + thumbY, BAR_W, thumbH, C_THUMB);
    }

    private void fillBook(GuiGraphics g, int bx, int by, int w, int h, int color) {
        int x = bookX + bx * scale, y = bookY + by * scale;
        g.fill(x, y, x + w * scale, y + h * scale, color);
    }

    // ---------------------------------------------------------------- input
    private void move(int delta) {
        int n = BestiaryData.entries().size();
        if (n == 0) return;
        int ns = Math.max(0, Math.min(n - 1, selected + delta));
        if (ns != selected) { selected = ns; descScroll = 0; }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int k = event.key();
        if (k == GLFW.GLFW_KEY_W || k == GLFW.GLFW_KEY_UP) { move(-1); return true; }
        if (k == GLFW.GLFW_KEY_S || k == GLFW.GLFW_KEY_DOWN) { move(1); return true; }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        double bx = (mouseX - bookX) / scale;
        if (bx >= 100) { // mitad derecha
            descScroll = Math.max(0, Math.min(maxScroll(), descScroll - (int) Math.signum(scrollY) * LINE_H));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double bx = (event.x() - bookX) / scale, by = (event.y() - bookY) / scale;
        // barrita
        if (bx >= BAR_X - 1 && bx <= BAR_X + BAR_W + 1 && by >= DESC_Y && by <= DESC_Y + DESC_H) {
            draggingBar = true;
            scrollFromMouse(by);
            return true;
        }
        // click en una fila de la lista
        if (bx >= LIST_X && bx <= LIST_X + 65 && by >= LIST_TOP && by < LIST_TOP + VISIBLE_ROWS * ROW_STEP) {
            int idx = listOffset() + (int) ((by - LIST_TOP) / ROW_STEP);
            if (idx < BestiaryData.entries().size()) { selected = idx; descScroll = 0; return true; }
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
}
