package com.example.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Selector visual con cuadricula: cada opcion es un cuadro con su dibujo (item, particula, forma, color, cara...).
 * Tiene buscador, desplazamiento con la rueda y, si hace falta, una prueba rapida con Tab.
 */
public class ChoiceScreen extends Screen {

    /** Dibujo de una opcion dentro de su cuadro. */
    public interface Icon {
        void draw(GuiGraphics g, int x, int y, int w, int h);
    }

    public record Option(String value, String label, Icon icon) {}

    private static final int GAP = 4;

    private final Screen parent;
    private final String title;
    private final List<Option> all;
    private final String selected;
    private final Consumer<String> onPick;
    private final Consumer<String> onPreview;
    private final int tileW, tileH;
    private final boolean labels;
    private List<Option> shown;
    private EditBox search;
    private int scroll = 0;
    private int lastMouseX, lastMouseY;

    /**
     * @param labels true = el nombre se escribe debajo del dibujo; false = solo aparece abajo al pasar el mouse
     * @param onPreview accion de Tab sobre una opcion (por ejemplo escuchar un sonido), o null
     */
    public ChoiceScreen(Screen parent, String title, List<Option> options, String selected, Consumer<String> onPick,
                        Consumer<String> onPreview, int tileW, int tileH, boolean labels) {
        super(Component.literal(title));
        this.parent = parent;
        this.title = title;
        this.all = options;
        this.shown = options;
        this.selected = selected;
        this.onPick = onPick;
        this.onPreview = onPreview;
        this.tileW = tileW;
        this.tileH = tileH;
        this.labels = labels;
    }

    @Override
    protected void init() {
        search = new EditBox(font, panelX() + 60, panelY() + 20, Math.min(220, panelW() - 80), 14, Component.literal("Buscar"));
        search.setMaxLength(40);
        search.setResponder(text -> refilter());
        addRenderableWidget(search);
        setInitialFocus(search);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public boolean shouldCloseOnEsc() { return false; }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
    }

    private void refilter() {
        String q = search.getValue().trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            shown = all;
        } else {
            List<Option> out = new ArrayList<>();
            for (Option o : all) {
                if (o.label().toLowerCase(Locale.ROOT).contains(q) || o.value().toLowerCase(Locale.ROOT).contains(q)) out.add(o);
            }
            shown = out;
        }
        scroll = 0;
    }

    // ------------------------------------------------------------ medidas
    private int panelW() { return Math.min(width - 24, 680); }
    private int panelH() { return height - 40; }
    private int panelX() { return (width - panelW()) / 2; }
    private int panelY() { return 20; }
    private int gridX() { return panelX() + 8; }
    private int gridY() { return panelY() + 42; }
    private int gridW() { return panelW() - 24; }
    private int gridH() { return panelH() - 42 - 34; }
    private int cols() { return Math.max(1, (gridW() + GAP) / (tileW + GAP)); }
    private int rowsVisible() { return Math.max(1, (gridH() + GAP) / (tileH + GAP)); }
    private int totalRows() { return (shown.size() + cols() - 1) / cols(); }
    private int maxScroll() { return Math.max(0, totalRows() - rowsVisible()); }

    private int tileAt(int mx, int my) {
        if (mx < gridX() || my < gridY()) return -1;
        int cx = (mx - gridX()) / (tileW + GAP), cy = (my - gridY()) / (tileH + GAP);
        if ((mx - gridX()) % (tileW + GAP) >= tileW || (my - gridY()) % (tileH + GAP) >= tileH) return -1;
        if (cx >= cols() || cy >= rowsVisible()) return -1;
        int index = (scroll + cy) * cols() + cx;
        return index >= 0 && index < shown.size() ? index : -1;
    }

    private String fit(String text, int maxW) {
        if (font.width(text) <= maxW) return text;
        while (text.length() > 1 && font.width(text + "..") > maxW) text = text.substring(0, text.length() - 1);
        return text + "..";
    }

    // ------------------------------------------------------------ dibujo
    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        lastMouseX = mouseX;
        lastMouseY = mouseY;
        g.fill(0, 0, width, height, 0xC0000000);
        g.fill(panelX(), panelY(), panelX() + panelW(), panelY() + panelH(), 0xF0141414);
        g.drawString(font, title, panelX() + 8, panelY() + 6, 0xFF9FE870, true);
        g.drawString(font, "Buscar:", panelX() + 8, panelY() + 23, 0xFFAAAAAA, true);
        g.drawString(font, shown.size() + " opciones", panelX() + panelW() - 8 - font.width(shown.size() + " opciones"), panelY() + 6, 0xFF888888, true);

        scroll = Math.max(0, Math.min(scroll, maxScroll()));
        int hovered = tileAt(mouseX, mouseY);
        int cols = cols();
        for (int row = 0; row < rowsVisible(); row++) {
            for (int col = 0; col < cols; col++) {
                int index = (scroll + row) * cols + col;
                if (index >= shown.size()) break;
                Option o = shown.get(index);
                int x = gridX() + col * (tileW + GAP), y = gridY() + row * (tileH + GAP);
                boolean isSelected = o.value().equals(selected);
                g.fill(x, y, x + tileW, y + tileH, index == hovered ? 0xFF3A3A3A : 0xFF222222);
                int border = isSelected ? 0xFF9FE870 : (index == hovered ? 0xFFFFD27F : 0xFF444444);
                g.fill(x, y, x + tileW, y + 1, border);
                g.fill(x, y + tileH - 1, x + tileW, y + tileH, border);
                g.fill(x, y, x + 1, y + tileH, border);
                g.fill(x + tileW - 1, y, x + tileW, y + tileH, border);
                int labelH = labels && o.icon() != null ? 11 : 0;
                if (o.icon() != null) o.icon().draw(g, x + 2, y + 2, tileW - 4, tileH - 4 - labelH);
                if (labels) {
                    String text = fit(o.label(), tileW - 6);
                    if (o.icon() == null) g.drawString(font, text, x + 4, y + (tileH - 8) / 2, 0xFFFFFFFF, true);
                    else g.drawString(font, text, x + (tileW - font.width(text)) / 2, y + tileH - 11, 0xFFDDDDDD, true);
                }
            }
        }
        if (shown.isEmpty()) g.drawString(font, "No hay opciones con ese nombre", gridX() + 4, gridY() + 4, 0xFFFFAAAA, true);

        // barra de desplazamiento
        if (maxScroll() > 0) {
            int trackX = panelX() + panelW() - 12, trackH = gridH();
            g.fill(trackX, gridY(), trackX + 6, gridY() + trackH, 0xFF2A2A2A);
            int thumbH = Math.max(14, trackH * rowsVisible() / totalRows());
            int thumbY = gridY() + (trackH - thumbH) * scroll / maxScroll();
            g.fill(trackX, thumbY, trackX + 6, thumbY + thumbH, 0xFF6FA8FF);
        }

        // nombre de la opcion bajo el mouse y ayuda
        int barY = panelY() + panelH() - 30;
        g.fill(panelX(), barY, panelX() + panelW(), panelY() + panelH(), 0xFF0C0C0C);
        if (hovered >= 0) {
            Option o = shown.get(hovered);
            String text = o.label().equals(o.value()) || o.value().isEmpty() ? o.label() : o.label() + "   (" + o.value() + ")";
            g.drawString(font, fit(text, panelW() - 16), panelX() + 8, barY + 4, 0xFFFFFFFF, true);
        }
        String help = "Clic = elegir | Enter = elegir la primera | rueda = desplazar | " + (onPreview != null ? "Tab = probar | " : "") + "Esc = cancelar";
        g.drawString(font, help, panelX() + 8, barY + 16, 0xFF888888, true);

        super.render(g, mouseX, mouseY, partialTick); // el buscador
    }

    // ------------------------------------------------------------ entrada
    private void pick(Option option) {
        Minecraft.getInstance().setScreen(parent);
        onPick.accept(option.value());
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int index = tileAt((int) event.x(), (int) event.y());
        if (index >= 0) {
            pick(shown.get(index));
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll = Math.max(0, Math.min(maxScroll(), scroll + (scrollY > 0 ? -1 : 1)));
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            Minecraft.getInstance().setScreen(parent);
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            if (!shown.isEmpty()) pick(shown.get(0));
            return true;
        }
        if (key == GLFW.GLFW_KEY_TAB && onPreview != null) {
            int index = tileAt(lastMouseX, lastMouseY);
            if (index >= 0) onPreview.accept(shown.get(index).value());
            return true;
        }
        return super.keyPressed(event);
    }
}