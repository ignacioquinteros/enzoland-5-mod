package com.example.client.gui;

import com.example.client.CinematicPlayer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Elegir los pixeles de los ojos sobre la cara ampliada de la skin. Con eso el sistema genera solo el
 * pestaneo (los parpados bajan sobre los pixeles del ojo) y la mirada (la pupila se mueve dentro del ojo).
 */
public class EyePickScreen extends Screen {

    private record Btn(String id, String label, int x, int y, int w, int h) {
        boolean contains(int mx, int my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final Screen parent;
    private final String actorId;
    private final CinematicPlayer.FaceData face;
    private final int n;
    private final boolean[] area;
    private final boolean[] pupil;
    private int lid;                 // color del parpado en RGB, -1 = automatico (el tono de piel)
    private int tool = 0;            // 0 = ojo, 1 = pupila, 2 = borrar, 3 = color de parpado
    private boolean painting = false;
    private float pupilScale = 0.6f;   // tamano de la pupila al moverse
    private int previewLid = 0, previewQx = 0, previewQy = 0;

    public EyePickScreen(Screen parent, String actorId, CinematicPlayer.FaceData face) {
        super(Component.literal("Ojos"));
        this.parent = parent;
        this.actorId = actorId;
        this.face = face;
        this.n = face.size();
        this.area = new boolean[n * n];
        this.pupil = new boolean[n * n];

        CinematicPlayer.EyeSelection selection = CinematicPlayer.eyeSelection(actorId);
        for (int[] p : selection.area()) if (inside(p[0], p[1])) area[p[1] * n + p[0]] = true;
        for (int[] p : selection.pupil()) {
            if (!inside(p[0], p[1])) continue;
            pupil[p[1] * n + p[0]] = true;
            area[p[1] * n + p[0]] = true;
        }
        this.lid = selection.lid();
        this.pupilScale = selection.pupilScale();
    }

    private boolean inside(int x, int y) { return x >= 0 && y >= 0 && x < n && y < n; }

    @Override public boolean isPauseScreen() { return false; }

    @Override public boolean shouldCloseOnEsc() { return false; }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
    }

    // ------------------------------------------------------------ medidas
    private int cell() {
        int byHeight = (height - 150) / n;
        int byWidth = (width - 60) / (2 * n);
        return Math.max(2, Math.min(20, Math.min(byHeight, byWidth)));
    }

    private int gridX() { return 16; }
    private int gridY() { return 52; }
    private int previewX() { return gridX() + n * cell() + 24; }

    private static List<int[]> points(boolean[] mask, int n) {
        List<int[]> list = new ArrayList<>();
        for (int i = 0; i < mask.length; i++) if (mask[i]) list.add(new int[]{i % n, i / n});
        return list;
    }

    // ------------------------------------------------------------ botones
    private List<Btn> buttons() {
        List<Btn> list = new ArrayList<>();
        String[][] tools = {{"t0", "Ojo"}, {"t1", "Pupila"}, {"t2", "Borrar"}, {"t3", "Color de parpado"},
                {"auto", "Detectar"}, {"clear", "Limpiar"}};
        int x = 8;
        for (String[] t : tools) {
            int w = font.width(t[1]) + 10;
            list.add(new Btn(t[0], t[1], x, 4, w, 16));
            x += w + 4;
        }

        int px = previewX();
        int py = gridY() + n * cell() + 8;
        String[][] lids = {{"l0", "Abiertos"}, {"l2", "Entornados"}, {"l4", "Cerrados"}};
        int bx = px;
        for (String[] b : lids) {
            int w = font.width(b[1]) + 10;
            list.add(new Btn(b[0], b[1], bx, py, w, 16));
            bx += w + 4;
        }
        String[][] looks = {{"c", "Centro"}, {"L", "Izq."}, {"R", "Der."}, {"U", "Arriba"}, {"D", "Abajo"}};
        bx = px;
        for (String[] b : looks) {
            int w = font.width(b[1]) + 10;
            list.add(new Btn(b[0], b[1], bx, py + 20, w, 16));
            bx += w + 4;
        }

        list.add(new Btn("ps-", "-", previewX(), py + 40, 18, 16));
        list.add(new Btn("ps+", "+", previewX() + 22, py + 40, 18, 16));
        list.add(new Btn("ok", "Aceptar", width / 2 - 90, height - 24, 80, 18));
        list.add(new Btn("cancel", "Cancelar", width / 2 + 10, height - 24, 80, 18));
        return list;
    }

    private boolean isChosen(String id) {
        return switch (id) {
            case "t0" -> tool == 0;
            case "t1" -> tool == 1;
            case "t2" -> tool == 2;
            case "t3" -> tool == 3;
            case "l0" -> previewLid == 0;
            case "l2" -> previewLid == 2;
            case "l4" -> previewLid == 4;
            case "c" -> previewQx == 0 && previewQy == 0;
            case "L" -> previewQx == -2;
            case "R" -> previewQx == 2;
            case "U" -> previewQy == -1;
            case "D" -> previewQy == 1;
            default -> false;
        };
    }

    private void onButton(String id) {
        switch (id) {
            case "t0" -> tool = 0;
            case "t1" -> tool = 1;
            case "t2" -> tool = 2;
            case "t3" -> tool = 3;
            case "auto" -> {
                List<List<int[]>> found = CinematicPlayer.autoDetectEyes(face.pixels(), n);
                java.util.Arrays.fill(area, false);
                java.util.Arrays.fill(pupil, false);
                for (int[] p : found.get(0)) area[p[1] * n + p[0]] = true;
                for (int[] p : found.get(1)) pupil[p[1] * n + p[0]] = true;
            }
            case "clear" -> {
                java.util.Arrays.fill(area, false);
                java.util.Arrays.fill(pupil, false);
                lid = -1;
            }
            case "l0" -> previewLid = 0;
            case "l2" -> previewLid = 2;
            case "l4" -> previewLid = 4;
            case "c" -> { previewQx = 0; previewQy = 0; }
            case "L" -> { previewQx = -2; previewQy = 0; }
            case "R" -> { previewQx = 2; previewQy = 0; }
            case "U" -> { previewQx = 0; previewQy = -1; }
            case "D" -> { previewQx = 0; previewQy = 1; }
            case "ok" -> {
                CinematicPlayer.setEyeSelection(actorId, points(area, n), points(pupil, n), lid, pupilScale);
                Minecraft.getInstance().setScreen(parent);
            }
            case "ps-" -> pupilScale = Math.max(0.2f, Math.round((pupilScale - 0.1f) * 10f) / 10f);
            case "ps+" -> pupilScale = Math.min(1.0f, Math.round((pupilScale + 0.1f) * 10f) / 10f);
            case "cancel" -> Minecraft.getInstance().setScreen(parent);
            default -> { }
        }
    }

    // ------------------------------------------------------------ dibujo
    private static void border(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }

    private void drawFace(GuiGraphics g, int[] pixels, int ox, int oy, boolean overlays) {
        int cell = cell();
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                int i = y * n + x;
                int c = pixels[i];
                int color = ((c >>> 24) & 255) == 0 ? 0xFF303030 : (0xFF000000 | (c & 0xFFFFFF));
                int cx = ox + x * cell, cy = oy + y * cell;
                g.fill(cx, cy, cx + cell, cy + cell, color);
                if (!overlays) continue;
                if (area[i]) border(g, cx, cy, cell, cell, 0xFF00E5FF);
                if (pupil[i]) {
                    int inset = Math.max(1, cell / 3);
                    g.fill(cx + inset, cy + inset, cx + cell - inset, cy + cell - inset, 0xFFFF40FF);
                }
            }
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0xE0101010);

        g.drawString(font, "Ojos de " + actorId + ": elegi los pixeles", 8, 26, 0xFFFFD27F, true);
        g.drawString(font, "1) Ojo: pinta el ojo entero (blanco y pupila).  2) Pupila: pinta solo la pupila.  3) Color de parpado: toca un pixel de piel.",
                8, 38, 0xFFAAAAAA, true);

        drawFace(g, face.pixels(), gridX(), gridY(), true);
        int[] preview = CinematicPlayer.previewEyes(face.pixels(), n, points(area, n), points(pupil, n), lid, pupilScale,
                previewLid, previewQx, previewQy);
        drawPreview(g, preview, n * CinematicPlayer.eyeUpscale(n), previewX(), gridY());
        g.drawString(font, "Original (celeste = ojo, violeta = pupila)", gridX(), gridY() - 10, 0xFF00E5FF, true);
        g.drawString(font, "Vista previa", previewX(), gridY() - 10, 0xFF9FE870, true);

        for (Btn b : buttons()) {
            boolean hover = b.contains(mouseX, mouseY);
            int bg = isChosen(b.id()) ? 0xE0406080 : (hover ? 0xE0505050 : 0xC0202020);
            g.fill(b.x(), b.y(), b.x() + b.w(), b.y() + b.h(), bg);
            g.fill(b.x(), b.y() + b.h() - 1, b.x() + b.w(), b.y() + b.h(), 0xFFFFD27F);
            g.drawString(font, b.label(), b.x() + (b.w() - font.width(b.label())) / 2, b.y() + (b.h() - 8) / 2, 0xFFFFFFFF, true);
        }

        // muestra del color de parpado
        int sx = width - 130;
        g.drawString(font, "Parpado:", sx - 50, 8, 0xFFFFFFFF, true);
        if (lid >= 0) g.fill(sx, 4, sx + 16, 20, 0xFF000000 | lid);
        else g.drawString(font, "auto", sx, 8, 0xFFAAAAAA, true);

        int py = gridY() + n * cell() + 8;
        g.drawString(font, String.format(java.util.Locale.ROOT, "Tamano de pupila: %d%%", Math.round(pupilScale * 100)),
                previewX() + 46, py + 44, 0xFFFFFFFF, true);
        int areaCount = 0, pupilCount = 0;
        for (int i = 0; i < area.length; i++) { if (area[i]) areaCount++; if (pupil[i]) pupilCount++; }
        if (pupilCount > 0 && areaCount == pupilCount) {
            g.drawString(font, "Falta el blanco del ojo: pintalo tambien con la herramienta Ojo, asi la pupila tiene lugar para moverse.",
                    8, height - 40, 0xFFFF8080, true);
        }
    }

    /** Dibuja la vista previa, que puede tener mas pixeles que la cara original (la cara se amplia para poder achicar la pupila). */
    private void drawPreview(GuiGraphics g, int[] pixels, int r, int ox, int oy) {
        int box = n * cell();
        for (int y = 0; y < r; y++) {
            for (int x = 0; x < r; x++) {
                int c = pixels[y * r + x];
                int color = ((c >>> 24) & 255) == 0 ? 0xFF303030 : (0xFF000000 | (c & 0xFFFFFF));
                g.fill(ox + x * box / r, oy + y * box / r, ox + (x + 1) * box / r, oy + (y + 1) * box / r, color);
            }
        }
    }

    // ------------------------------------------------------------ entrada
    private void paintAt(int mx, int my) {
        int cell = cell();
        int cx = mx - gridX(), cy = my - gridY();
        if (cx < 0 || cy < 0) return;
        cx /= cell;
        cy /= cell;
        if (!inside(cx, cy)) return;
        int i = cy * n + cx;
        switch (tool) {
            case 0 -> area[i] = true;
            case 1 -> { pupil[i] = true; area[i] = true; }
            case 2 -> { area[i] = false; pupil[i] = false; }
            case 3 -> { if (((face.pixels()[i] >>> 24) & 255) > 0) lid = face.pixels()[i] & 0xFFFFFF; }
            default -> { }
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int mx = (int) event.x(), my = (int) event.y();
        for (Btn b : buttons()) {
            if (b.contains(mx, my)) {
                onButton(b.id());
                return true;
            }
        }
        painting = true;
        paintAt(mx, my);
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (painting && tool != 3) paintAt((int) event.x(), (int) event.y());
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        painting = false;
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
            Minecraft.getInstance().setScreen(parent);
        }
        return true;
    }
}