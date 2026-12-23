package com.example.client.gui;

import com.example.client.MapClientState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import com.example.client.FeaturedPlayers;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.world.entity.player.PlayerSkin;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import com.example.client.ZoneTerrainClient;
import net.minecraft.resources.Identifier;
import com.example.client.PortalClientState;
import com.example.network.PortalTravelPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import java.util.List;

public class MapScreen extends Screen {

    // --- Editar estos 3 nombres de mundo para que coincidan con tu servidor ---
    private static final String[] DIM_WORLDS = {"world", "world_nether", "world_the_end"};
    private static final String[] DIM_LABELS = {"Overworld", "Inframundo", "Dimension propia"};

    private static final double MIN_BLOCKS_PER_PIXEL = 0.5;  // mas zoom in
    private static final double MAX_BLOCKS_PER_PIXEL = 16.0; // mas zoom out
    private double blocksPerPixel = 4.0;
    private static final int PANEL_W = 160;

    private static final int C_FOG = 0xFF141414;
    private static final int C_ZONE_FILL = 0x552ECC71;
    private static final int C_ZONE_BORDER = 0xFF2ECC71;
    private static final int C_ZONE_SELECTED = 0x55FFE066;
    private static final int C_ZONE_SELECTED_OVERLAY = 0x33FFE066; // tinte encima del terreno real cuando esta seleccionada
    private static final int C_PLAYER_OTHER = 0xFF55AAFF;
    private static final int C_PLAYER_SELF = 0xFFFFFFFF;
    private static final int C_BTN = 0xFFCFC7B8;
    private static final int C_BTN_SEL_BG = 0x66FFFFFF;

    private static final Identifier PORTAL_ICON = Identifier.fromNamespaceAndPath("enzoland-5-mod", "textures/gui/hud/portal_icon.png");

    private static final Identifier PORTAL_ICON_DISABLED = Identifier.fromNamespaceAndPath("enzoland-5-mod", "textures/gui/hud/portal_icon_disabled.png");

    // --- Tamanos base de los iconos y efecto hover ---
    private static final int PORTAL_SIZE = 16;       // la textura es de 32x32: 16 (o 8) escala limpio
    private static final int FACE_SIZE = 10;
    private static final float HOVER_SCALE = 1.25f;  // cuanto crece el icono al pasar el mouse
    private static final float HOVER_SPEED = 20f;    // que tan rapido hace la transicion (mas alto = mas rapido)

    private final Map<String, Float> hoverAnim = new HashMap<>();
    private long lastFrameNanos = 0;
    private float frameDt = 0.016f;
    private int mouseXi = -1, mouseYi = -1;

    private int currentDim = 0;
    private double worldOriginX, worldOriginZ; // coordenada del mundo que cae en la esquina superior izquierda del viewport
    private int viewX0, viewY0, viewW, viewH;

    private boolean dragging = false;
    private int pressX, pressY;
    private boolean movedPastThreshold = false;

    private String selectedZoneId = null;

    private final String travelFromPortalId;

    public MapScreen() { this(null); }

    public MapScreen(String travelFromPortalId) {
        super(Component.literal("Mapa"));
        this.travelFromPortalId = travelFromPortalId;
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    protected void init() {
        super.init();
        viewX0 = 10;
        viewY0 = 10;
        viewW = width - 20 - PANEL_W - 10;
        viewH = height - 20;

        var player = Minecraft.getInstance().player;
        if (player != null) {
            worldOriginX = player.getX() - (viewW / 2.0) * blocksPerPixel;
            worldOriginZ = player.getZ() - (viewH / 2.0) * blocksPerPixel;
        }
    }

    private int screenX(double worldX) { return viewX0 + (int) ((worldX - worldOriginX) / blocksPerPixel); }
    private int screenY(double worldZ) { return viewY0 + (int) ((worldZ - worldOriginZ) / blocksPerPixel); }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        long now = System.nanoTime();
        frameDt = lastFrameNanos == 0 ? 0.016f : Math.min(0.1f, (now - lastFrameNanos) / 1_000_000_000f);
        lastFrameNanos = now;
        mouseXi = mouseX;
        mouseYi = mouseY;
        updateHover();

        g.fill(0, 0, width, height, 0xC0000000);

        g.enableScissor(viewX0, viewY0, viewX0 + viewW, viewY0 + viewH);
        g.fill(viewX0, viewY0, viewX0 + viewW, viewY0 + viewH, C_FOG);
        renderZones(g);
        renderPlayers(g);
        renderPortals(g);
        renderCursor(g, mouseX, mouseY);
        g.disableScissor();

        renderDimensionButtons(g);
        renderPanel(g);

        super.render(g, mouseX, mouseY, partialTick);
    }

    private String currentWorldName() { return DIM_WORLDS[currentDim]; }

    // ------------------------------------------------------------ hover
    private boolean hoverEnabled() {
        if (dragging && movedPastThreshold) return false;
        return mouseXi >= viewX0 && mouseXi <= viewX0 + viewW && mouseYi >= viewY0 && mouseYi <= viewY0 + viewH;
    }

    private boolean isOver(int cx, int cy, int half) {
        return mouseXi >= cx - half && mouseXi <= cx + half && mouseYi >= cy - half && mouseYi <= cy + half;
    }

    private float scaleOf(String key) {
        return hoverAnim.getOrDefault(key, 1f);
    }

    private void animateTo(String key, boolean hovered) {
        float cur = hoverAnim.getOrDefault(key, 1f);
        float target = hovered ? HOVER_SCALE : 1f;
        cur += (target - cur) * (1f - (float) Math.exp(-frameDt * HOVER_SPEED));
        if (Math.abs(target - cur) < 0.005f) cur = target;
        hoverAnim.put(key, cur);
    }

    /** Actualiza una vez por frame el tamano animado de cada icono (jugadores y portales). */
    private void updateHover() {
        boolean enabled = hoverEnabled();

        for (MapClientState.PlayerPos p : MapClientState.positions()) {
            if (!p.world.equals(currentWorldName())) continue;
            int x = screenX(p.x), y = screenY(p.z);
            animateTo("p:" + p.uuid, enabled && isOver(x, y, FACE_SIZE / 2 + 1));
        }

        for (PortalClientState.Portal p : PortalClientState.all()) {
            if (!p.unlocked) continue;
            if (!p.world.equals(currentWorldName())) continue;
            boolean isSource = p.id.equals(travelFromPortalId);
            int x = screenX(p.x), y = screenY(p.z);
            animateTo("t:" + p.id, enabled && !isSource && isOver(x, y, PORTAL_SIZE / 2));
        }
    }

    // ------------------------------------------------------------ zonas
    private void renderZones(GuiGraphics g) {
        for (MapClientState.Zone z : MapClientState.zones()) {
            if (!z.world.equals(currentWorldName())) continue;
            if (!CodexData.isUnlocked(CodexCategory.ZONAS, z.id)) continue;

            int x0 = screenX(z.minX), y0 = screenY(z.minZ);
            int x1 = screenX(z.maxX), y1 = screenY(z.maxZ);
            if (x1 < viewX0 || x0 > viewX0 + viewW || y1 < viewY0 || y0 > viewY0 + viewH) continue;

            Identifier tex = ZoneTerrainClient.textureFor(z.id);
            boolean selected = z.id.equals(selectedZoneId);
            if (tex != null) {
                g.blit(tex, x0, y0, x1, y1, 0f, 1f, 0f, 1f);
                if (selected) g.fill(x0, y0, x1, y1, C_ZONE_SELECTED_OVERLAY);
            } else {
                g.fill(x0, y0, x1, y1, selected ? C_ZONE_SELECTED : C_ZONE_FILL);
            }

            g.fill(x0, y0, x1, y0 + 1, C_ZONE_BORDER);
            g.fill(x0, y1 - 1, x1, y1, C_ZONE_BORDER);
            g.fill(x0, y0, x0 + 1, y1, C_ZONE_BORDER);
            g.fill(x1 - 1, y0, x1, y1, C_ZONE_BORDER);

            String name = zoneName(z.id);
            float nameScale = 1.4f;
            int nameW = Math.round(font.width(name) * nameScale);
            g.pose().pushMatrix();
            g.pose().translate((x0 + x1) / 2f - nameW / 2f, y0 - 12);
            g.pose().scale(nameScale, nameScale);
            g.drawString(this.font, name, 0, 0, 0xFFFFFFFF, true);
            g.pose().popMatrix();
        }
    }

    private String zoneName(String id) {
        return CodexData.entries(CodexCategory.ZONAS).stream()
                .filter(e -> e.id().equals(id)).findFirst()
                .map(CodexData.Entry::name).orElse(id);
    }

    // ------------------------------------------------------------ jugadores
    private void renderPlayers(GuiGraphics g) {
        FeaturedPlayers.update(Minecraft.getInstance().level.players());

        // Dos pasadas: primero los iconos normales, despues los agrandados (asi el que tiene el mouse queda encima)
        for (int pass = 0; pass < 2; pass++) {
            for (MapClientState.PlayerPos p : MapClientState.positions()) {
                if (!p.world.equals(currentWorldName())) continue;
                float scale = scaleOf("p:" + p.uuid);
                boolean big = scale > 1.02f;
                if ((pass == 1) != big) continue;

                int x = screenX(p.x), y = screenY(p.z);
                int faceSize = Math.round(FACE_SIZE * scale);
                if (x < viewX0 - faceSize || x > viewX0 + viewW + faceSize
                        || y < viewY0 - faceSize || y > viewY0 + viewH + faceSize) continue;

                PlayerSkin skin = findSkin(p.uuid);
                int fx = x - faceSize / 2, fy = y - faceSize / 2;
                if (skin != null) {
                    PlayerFaceRenderer.draw(g, skin, fx, fy, faceSize);
                } else {
                    g.fill(fx, fy, fx + faceSize, fy + faceSize, 0xFF666666);
                }

                int nameW = font.width(p.name);
                int tagX = x - nameW / 2 - 2, tagY = fy + faceSize + 2;
                g.fill(tagX - 1, tagY - 1, tagX + nameW + 3, tagY + 9, 0xCC1A1A1A);
                g.drawString(this.font, p.name, tagX, tagY, 0xFF90EE90, false);
            }
        }
    }

    // ------------------------------------------------------------ portales
    private void renderPortals(GuiGraphics g) {
        for (int pass = 0; pass < 2; pass++) {
            for (PortalClientState.Portal p : PortalClientState.all()) {
                if (!p.unlocked) continue;
                if (!p.world.equals(currentWorldName())) continue;
                float scale = scaleOf("t:" + p.id);
                boolean big = scale > 1.02f;
                if ((pass == 1) != big) continue;

                int x = screenX(p.x), y = screenY(p.z);
                if (x < viewX0 || x > viewX0 + viewW || y < viewY0 || y > viewY0 + viewH) continue;

                boolean isSource = p.id.equals(travelFromPortalId);
                int size = Math.round(PORTAL_SIZE * scale);
                int x0 = x - size / 2, y0 = y - size / 2;
                // el portal de origen usa una version apagada del icono (con transparencia propia, sin cuadrado negro)
                g.blit(isSource ? PORTAL_ICON_DISABLED : PORTAL_ICON, x0, y0, x0 + size, y0 + size, 0f, 1f, 0f, 1f);
            }
        }

        if (travelFromPortalId != null) {
            String msg = "Selecciona un destino";
            int w = font.width(msg);
            g.drawString(this.font, msg, viewX0 + (viewW - w) / 2, viewY0 + viewH - 16, 0xFFFFE066, true);
        }
    }

    private PlayerSkin findSkin(UUID uuid) {
        for (var lp : Minecraft.getInstance().level.players()) {
            if (lp.getUUID().equals(uuid)) return lp.getSkin();
        }
        return FeaturedPlayers.cachedSkin(uuid);
    }

    private int dimButtonX(int i) { return viewX0 + 4 + i * 90; }

    private void renderDimensionButtons(GuiGraphics g) {
        for (int i = 0; i < DIM_LABELS.length; i++) {
            int x = dimButtonX(i), y = viewY0 + 4;
            boolean sel = i == currentDim;
            if (sel) g.fill(x - 2, y - 2, x + 84, y + 10, C_BTN_SEL_BG);
            g.drawString(this.font, DIM_LABELS[i], x, y, sel ? 0xFFFFFFFF : C_BTN, false);
        }
    }

    private void renderPanel(GuiGraphics g) {
        int px0 = viewX0 + viewW + 10, py0 = viewY0;
        g.fill(px0, py0, px0 + PANEL_W, py0 + viewH, 0xCC1A1A1A);

        MapClientState.Zone zone = selectedZoneId == null ? null :
                MapClientState.zones().stream().filter(z -> z.id.equals(selectedZoneId)).findFirst().orElse(null);

        if (zone == null) {
            g.drawString(this.font, "Selecciona una zona", px0 + 6, py0 + 6, 0xFFAAAAAA, false);
            return;
        }

        CodexData.Entry entry = CodexData.entries(CodexCategory.ZONAS).stream()
                .filter(e -> e.id().equals(zone.id)).findFirst().orElse(null);
        String title = entry != null ? entry.name() : zone.id;
        g.drawString(this.font, title, px0 + 6, py0 + 6, 0xFFFFFFFF, false);

        if (entry != null) {
            int y = py0 + 18;
            for (FormattedCharSequence line : font.split(Component.literal(entry.description()), PANEL_W - 12)) {
                g.drawString(this.font, line, px0 + 6, y, 0xFFCCCCCC, false);
                y += 10;
            }
        }
        // TODO: cuando definamos el modelo de objetivos por zona, la lista va aca abajo.
    }

    private void renderCursor(GuiGraphics g, int mouseX, int mouseY) {
        if (mouseX < viewX0 || mouseX > viewX0 + viewW || mouseY < viewY0 || mouseY > viewY0 + viewH) return;
        drawHollowCircle(g, mouseX, mouseY, 0xFFFFFFFF);
    }

    private static final int[][] CIRCLE_POINTS = {
            {-1, -3}, {0, -3}, {1, -3},
            {-2, -2}, {2, -2},
            {-3, -1}, {3, -1},
            {-3, 0}, {3, 0},
            {-3, 1}, {3, 1},
            {-2, 2}, {2, 2},
            {-1, 3}, {0, 3}, {1, 3}
    };

    private void drawHollowCircle(GuiGraphics g, int cx, int cy, int color) {
        for (int[] p : CIRCLE_POINTS) {
            g.fill(cx + p[0], cy + p[1], cx + p[0] + 1, cy + p[1] + 1, color);
        }
    }

    private void plot(GuiGraphics g, int x, int y, int color) {
        g.fill(x, y, x + 1, y + 1, color);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (event.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_M) { onClose(); return true; }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        for (int i = 0; i < DIM_LABELS.length; i++) {
            int x = dimButtonX(i), y = viewY0 + 4;
            if (event.x() >= x - 2 && event.x() <= x + 84 && event.y() >= y - 2 && event.y() <= y + 10) {
                currentDim = i;
                return true;
            }
        }

        if (event.x() >= viewX0 && event.x() <= viewX0 + viewW && event.y() >= viewY0 && event.y() <= viewY0 + viewH) {
            dragging = true;
            pressX = (int) event.x();
            pressY = (int) event.y();
            movedPastThreshold = false;
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragging) {
            worldOriginX -= dx * blocksPerPixel;
            worldOriginZ -= dy * blocksPerPixel;
            if (Math.abs(event.x() - pressX) > 3 || Math.abs(event.y() - pressY) > 3) movedPastThreshold = true;
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX < viewX0 || mouseX > viewX0 + viewW || mouseY < viewY0 || mouseY > viewY0 + viewH) {
            return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }

        double worldXBefore = worldOriginX + (mouseX - viewX0) * blocksPerPixel;
        double worldZBefore = worldOriginZ + (mouseY - viewY0) * blocksPerPixel;

        double factor = scrollY > 0 ? 0.85 : 1.0 / 0.85;
        blocksPerPixel = Math.max(MIN_BLOCKS_PER_PIXEL, Math.min(MAX_BLOCKS_PER_PIXEL, blocksPerPixel * factor));

        worldOriginX = worldXBefore - (mouseX - viewX0) * blocksPerPixel;
        worldOriginZ = worldZBefore - (mouseY - viewY0) * blocksPerPixel;
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging && !movedPastThreshold) {
            if (travelFromPortalId != null) {
                selectPortalDestinationAt((int) event.x(), (int) event.y());
            } else {
                selectZoneAt((int) event.x(), (int) event.y());
            }
        }
        dragging = false;
        return super.mouseReleased(event);
    }

    private void selectPortalDestinationAt(int mx, int my) {
        int half = PORTAL_SIZE / 2 + 1;
        for (PortalClientState.Portal p : PortalClientState.all()) {
            if (!p.unlocked || p.id.equals(travelFromPortalId)) continue;
            if (!p.world.equals(currentWorldName())) continue;
            int x = screenX(p.x), y = screenY(p.z);
            if (mx >= x - half && mx <= x + half && my >= y - half && my <= y + half) {
                ClientPlayNetworking.send(new PortalTravelPayload(travelFromPortalId, p.id));
                onClose();
                return;
            }
        }
    }

    private void selectZoneAt(int mx, int my) {
        for (MapClientState.Zone z : MapClientState.zones()) {
            if (!z.world.equals(currentWorldName())) continue;
            if (!CodexData.isUnlocked(CodexCategory.ZONAS, z.id)) continue;
            int x0 = screenX(z.minX), y0 = screenY(z.minZ);
            int x1 = screenX(z.maxX), y1 = screenY(z.maxZ);
            if (mx >= x0 && mx <= x1 && my >= y0 && my <= y1) {
                selectedZoneId = z.id;
                return;
            }
        }
    }
}