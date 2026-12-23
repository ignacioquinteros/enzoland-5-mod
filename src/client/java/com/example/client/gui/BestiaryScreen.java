package com.example.client.gui;

import com.example.client.Enzoland5MODClient;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;
import java.util.List;
import com.example.network.BestiarySeenPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public class BestiaryScreen extends Screen {

    // ====== Texturas (assets/enzoland-5-mod/textures/gui/bestiary/) ======
    private static final String NS = "enzoland-5-mod";
    private static Identifier tex(String n) { return Identifier.fromNamespaceAndPath(NS, "textures/gui/bestiary/" + n + ".png"); }
    private static final Identifier BOOK = tex("book");                 // 200x150, hojas vacias
    private static final Identifier ROW_ICON = tex("row_icon");         // 5x4
    private static final Identifier ROW_DIVIDER = tex("row_divider");   // 65x1
    private static final Identifier ROW_SELECTED = tex("row_selected"); // 64x7 (barra negra + icono blanco)
    private static final Identifier ROW_ICON_NEW = tex("row_icon_new"); // 5x4, coronita amarilla

    // ====== Coordenadas dentro del libro (pixeles de textura 200x150) ======
    private static final int BOOK_W = 200, BOOK_H = 150;
    private static final int LIST_X = 21;
    private static final int LIST_TOP = 30;
    private static final int ROW_STEP = 10;
    private static final int VISIBLE_ROWS = 8;
    private static final int MAX_BAR_SLOT = 3;
    private static final int TEXT_X = 29;
    private static final int TEXT_MAX_W = 55;

    private static final int HDR_L_X = 21, HDR_L_W = 72;
    private static final int HDR_R_X = 99, HDR_R_W = 74;
    private static final int HDR_TEXT_Y = 22;

    private static final int ART_X = 104, ART_Y = 30, ART_W = 68, ART_H = 48;
    private static final int DESC_X = 106, DESC_Y = 82, DESC_W = 62, DESC_H = 41;
    private static final int BAR_X = 171, BAR_W = 2;
    private static final int LINE_H = 9; // en unidades de fuente

    // ====== TAMAÑO DEL TEXTO CHICO (filas de la lista + descripcion) ======
    // 1.0 = igual que los titulos. Probá 0.5 - 0.75. Se ajusta solo a pixeles enteros para que no se vea borroso.
    private static final float SMALL_TEXT_FACTOR = 0.4f;

    // ====== Colores (ARGB) ======
    private static final int C_WHITE = 0xFFFFFFFF;
    private static final int C_LIGHT = 0xFFE6E6E6;
    private static final int C_INK = 0xFF2B2A28;
    private static final int C_GRAY = 0xFF8F8169;
    private static final int C_TRACK = 0xFFAA987A;
    private static final int C_THUMB = 0xFF2B2A28;
    private static final int C_GOLD = 0xFFE8CF4A;

    // ====== Estado ======
    private int selected = 0;
    private int descScroll = 0; // en unidades de fuente chica
    private boolean draggingBar = false;
    private int scale = 4, bookX, bookY;
    private int textPx = 2; // pixeles de pantalla (GUI) por pixel de glifo en texto chico

    public BestiaryScreen() { super(Component.literal("Bestiario")); }

    @Override public boolean isPauseScreen() { return false; }

    // ---------------------------------------------------------------- layout
    @Override
    protected void init() {
        super.init();
        scale = Math.max(1, Math.min((int) (width * 0.96) / BOOK_W, (int) (height * 0.96) / BOOK_H));
        bookX = (width - BOOK_W * scale) / 2;
        bookY = (height - BOOK_H * scale) / 2;
        textPx = Math.max(1, Math.round(scale * SMALL_TEXT_FACTOR));
    }

    // ---------------------------------------------------------------- helpers
    private void sprite(GuiGraphics g, Identifier t, int bx, int by, int w, int h) {
        int x = bookX + bx * scale, y = bookY + by * scale;
        g.blit(t, x, y, x + w * scale, y + h * scale, 0.0f, 1.0f, 0.0f, 1.0f);
    }

    /** Texto GRANDE (encabezados): 1 unidad de fuente = 1 pixel de textura. */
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

    /** Texto CHICO de una fila, centrado verticalmente en la barra de 7px que empieza en (bx, by). */
    private void textSmallRow(GuiGraphics g, String s, int bx, int by, int color) {
        float yOff = (7f * scale - 7f * textPx) / 2f;
        g.pose().pushMatrix();
        g.pose().translate(bookX + bx * scale, bookY + by * scale + yOff);
        g.pose().scale(textPx, textPx);
        g.drawString(this.font, s, 0, 0, color, false);
        g.pose().popMatrix();
    }

    /** Ancho disponible en unidades de fuente chica para un ancho dado en pixeles de textura. */
    private int smallUnits(int bookUnits) { return bookUnits * scale / textPx; }

    private BestiaryData.Entry current() {
        List<BestiaryData.Entry> l = BestiaryData.entries();
        return l.isEmpty() ? null : l.get(selected);
    }

    private List<FormattedCharSequence> descLines() {
        BestiaryData.Entry e = current();
        if (e == null || !BestiaryData.isUnlocked(e.id())) return List.of();
        return font.split(Component.literal(e.description()), smallUnits(DESC_W));
    }

    private int visibleUnits() { return smallUnits(DESC_H); }

    private int maxScroll() { return Math.max(0, descLines().size() * LINE_H - visibleUnits()); }

    private int listOffset() { return Math.max(0, selected - MAX_BAR_SLOT); }

    // ---------------------------------------------------------------- render
    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0xC0000000);
        sprite(g, BOOK, 0, 0, BOOK_W, BOOK_H);

        textCentered(g, "Bestiario", HDR_L_X, HDR_L_W, HDR_TEXT_Y, C_WHITE);
        BestiaryData.Entry cur = current();
        if (cur != null) {
            String title = BestiaryData.isUnlocked(cur.id()) ? cur.name() : "???";
            textCentered(g, title, HDR_R_X, HDR_R_W, HDR_TEXT_Y, C_LIGHT);
            if (BestiaryData.markSeen(cur.id())) {
                ClientPlayNetworking.send(new BestiarySeenPayload(cur.id())); // el plugin la guarda como vista
            }
        }

        renderCompletion(g);
        renderList(g);
        renderCreatureArt(g, cur);
        renderDescription(g, cur);

        super.render(g, mouseX, mouseY, partialTick);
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
            String label = font.plainSubstrByWidth(unlocked ? e.name() : "???", smallUnits(TEXT_MAX_W));

            if (sel) {
                sprite(g, ROW_SELECTED, LIST_X, top + 1, 64, 7);
                textSmallRow(g, label, TEXT_X, top + 1, C_WHITE);
            } else {
                boolean isNew = unlocked && BestiaryData.isNew(e.id());
                sprite(g, isNew ? ROW_ICON_NEW : ROW_ICON, 22, top + 3, 5, 4);
                if (isNew) renderSparkles(g, top);
                textSmallRow(g, label, TEXT_X, top + 1, unlocked ? C_INK : C_GRAY);
            }
        }
    }

    /** Brillitos que aparecen y se apagan alrededor de la coronita dorada de una entrada nueva. */
    private void renderSparkles(GuiGraphics g, int rowTop) {
        long t = System.currentTimeMillis();
        for (int i = 0; i < 4; i++) {
            long period = 900 + i * 170L;              // cada brillito tiene su propio ritmo
            long shifted = t + i * 313L;
            long cycle = shifted / period;
            float p = (shifted % period) / (float) period; // 0..1 dentro del ciclo

            float a = 1f - Math.abs(p * 2f - 1f);      // sube y baja: 0 -> 1 -> 0
            if (a < 0.15f) continue;

            // posicion "aleatoria" distinta en cada ciclo
            long h = (cycle * 2654435761L + i * 40503L) & 0x7FFFFFFFL;
            int px = 19 + (int) (h % 10);              // x: 19..28 (antes del texto)
            int py = rowTop + 1 + (int) ((h / 10) % 8);// y: dentro de la fila

            int alpha = (int) (a * 255);
            fillBook(g, px, py, 1, 1, (alpha << 24) | 0xFFE066);
            if (a > 0.6f) { // en el punto mas brillante crece una crucecita
                int arm = ((alpha / 2) << 24) | 0xFFE066;
                fillBook(g, px - 1, py, 1, 1, arm);
                fillBook(g, px + 1, py, 1, 1, arm);
                fillBook(g, px, py - 1, 1, 1, arm);
                fillBook(g, px, py + 1, 1, 1, arm);
            }
        }
    }

    /** "10/10 especies descubiertas - 100% Conocimiento adquirido", arriba del libro. */
    private void renderCompletion(GuiGraphics g) {
        int total = BestiaryData.totalCount();
        int found = BestiaryData.unlockedCount();
        int pct = total == 0 ? 0 : found * 100 / total;
        String s = found + "/" + total + " especies descubiertas - " + pct + "% Conocimiento adquirido";

        int w = font.width(s) * textPx;
        float x = bookX + (BOOK_W * scale - w) / 2f;
        float y = bookY + 13 * scale - 8 * textPx - 2 * scale; // el papel empieza en y=13 de la textura

        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(textPx, textPx);
        g.drawString(this.font, s, 0, 0, pct >= 100 ? C_GOLD : C_LIGHT, false);
        g.pose().popMatrix();
    }

    /** HUECO RESERVADO para los dibujos de las criaturas (cuando existan). */
    private void renderCreatureArt(GuiGraphics g, BestiaryData.Entry e) {
        // TODO: dibujar la textura de la criatura en (ART_X, ART_Y, ART_W x ART_H) via sprite(...)
    }

    private void renderDescription(GuiGraphics g, BestiaryData.Entry e) {
        List<FormattedCharSequence> lines = descLines();
        int max = maxScroll();
        descScroll = Math.max(0, Math.min(descScroll, max));

        int sx = bookX + DESC_X * scale, sy = bookY + DESC_Y * scale;
        g.enableScissor(sx, sy, sx + DESC_W * scale, sy + DESC_H * scale);
        g.pose().pushMatrix();
        g.pose().translate(bookX + DESC_X * scale, bookY + DESC_Y * scale - descScroll * textPx);
        g.pose().scale(textPx, textPx);
        for (int i = 0; i < lines.size(); i++) {
            g.drawString(this.font, lines.get(i), 0, i * LINE_H, C_INK, false);
        }
        g.pose().popMatrix();
        g.disableScissor();

        // barrita lateral
        fillBook(g, BAR_X, DESC_Y, BAR_W, DESC_H, C_TRACK);
        int total = Math.max(1, lines.size() * LINE_H);
        int vis = visibleUnits();
        int thumbH = max == 0 ? DESC_H : Math.max(6, DESC_H * vis / total);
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
        if (k == GLFW.GLFW_KEY_B) { onClose(); return true; }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        double bx = (mouseX - bookX) / scale;
        if (bx >= 100) {
            descScroll = Math.max(0, Math.min(maxScroll(), descScroll - (int) Math.signum(scrollY) * LINE_H));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double bx = (event.x() - bookX) / scale, by = (event.y() - bookY) / scale;
        if (bx >= BAR_X - 1 && bx <= BAR_X + BAR_W + 1 && by >= DESC_Y && by <= DESC_Y + DESC_H) {
            draggingBar = true;
            scrollFromMouse(by);
            return true;
        }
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

    @Override
    public void removed() {
        super.removed();
        Enzoland5MODClient.setLocalBookOpen(false);
    }
}