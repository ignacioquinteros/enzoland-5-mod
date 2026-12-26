package com.example.client.gui;

import com.example.client.CinematicPlayer;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.io.InputStream;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Dibujos de las opciones del selector visual (ChoiceScreen). */
public final class ChoiceIcons {

    private ChoiceIcons() { }

    private static final Map<String, Identifier> PARTICLE_TEXTURES = new HashMap<>();
    private static final Map<String, int[]> SKIN_FACES = new HashMap<>();
    private static final Map<String, List<double[]>> SHAPE_POINTS = new HashMap<>();

    private static void border(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }

    // ------------------------------------------------------------ texto
    /** Cuadro con una palabra corta grande (por ejemplo un numero de puesto). */
    public static ChoiceScreen.Icon text(String label) {
        return (g, x, y, w, h) -> {
            var font = Minecraft.getInstance().font;
            g.drawString(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2, 0xFFFFE066, true);
        };
    }

    // ------------------------------------------------------------ items
    public static ChoiceScreen.Icon item(Item item) {
        ItemStack stack = new ItemStack(item);
        return (g, x, y, w, h) -> g.renderItem(stack, x + (w - 16) / 2, y + (h - 16) / 2);
    }

    /** Todos los items del juego (con una opcion "Ninguno" al principio). */
    public static List<ChoiceScreen.Option> itemOptions() {
        List<ChoiceScreen.Option> list = new ArrayList<>();
        list.add(new ChoiceScreen.Option("", "Ninguno", text("-")));
        for (Item item : BuiltInRegistries.ITEM) {
            if (item == Items.AIR) continue;
            Identifier id = BuiltInRegistries.ITEM.getKey(item);
            list.add(new ChoiceScreen.Option(id.toString(), new ItemStack(item).getHoverName().getString(), item(item)));
        }
        return list;
    }

    // ------------------------------------------------------------ particulas
    private static Identifier particleTexture(String name) {
        if (PARTICLE_TEXTURES.containsKey(name)) return PARTICLE_TEXTURES.get(name);
        Identifier result = null;
        try {
            var resources = Minecraft.getInstance().getResourceManager();
            var def = resources.getResource(Identifier.fromNamespaceAndPath("minecraft", "particles/" + name + ".json"));
            if (def.isPresent()) {
                try (Reader reader = def.get().openAsReader()) {
                    JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
                    if (root.has("textures") && root.getAsJsonArray("textures").size() > 0) {
                        JsonElement first = root.getAsJsonArray("textures").get(0);
                        Identifier tex = Identifier.parse(first.getAsString().contains(":") ? first.getAsString() : "minecraft:" + first.getAsString());
                        Identifier file = Identifier.fromNamespaceAndPath(tex.getNamespace(), "textures/particle/" + tex.getPath() + ".png");
                        if (resources.getResource(file).isPresent()) result = file;
                    }
                }
            }
        } catch (Exception ignored) { }
        PARTICLE_TEXTURES.put(name, result);
        return result;
    }

    public static ChoiceScreen.Icon particle(String name) {
        return (g, x, y, w, h) -> {
            Identifier tex = particleTexture(name);
            int s = Math.max(8, Math.min(w, h) - 4);
            int px = x + (w - s) / 2, py = y + (h - s) / 2;
            g.fill(x, y, x + w, y + h, 0x60000000);
            if (tex != null) g.blit(tex, px, py, px + s, py + s, 0.0f, 1.0f, 0.0f, 1.0f);
            else text(name.substring(0, 1).toUpperCase()).draw(g, x, y, w, h);
        };
    }

    // ------------------------------------------------------------ formas de los efectos
    public static ChoiceScreen.Icon shape(String shape) {
        return (g, x, y, w, h) -> {
            List<double[]> points = SHAPE_POINTS.computeIfAbsent(shape, CinematicPlayer::fxShapePreview);
            g.fill(x, y, x + w, y + h, 0x60000000);
            double scale = (h - 10) / 2.6;
            int cx = x + w / 2, baseY = y + h - 6;
            for (double[] p : points) {
                int sx = (int) Math.round(cx + (p[0] + p[2] * 0.45) * scale);
                int sy = (int) Math.round(baseY - (p[1] + p[2] * 0.22) * scale);
                if (sx < x || sy < y || sx >= x + w - 1 || sy >= y + h - 1) continue;
                g.fill(sx, sy, sx + 2, sy + 2, 0xFFFFC070);
            }
            g.fill(cx - 8, baseY + 2, cx + 8, baseY + 3, 0xFF555555); // el piso
        };
    }

    public static ChoiceScreen.Icon fxKind(String kind) {
        return (g, x, y, w, h) -> {
            int cx = x + w / 2, cy = y + h / 2;
            g.fill(x, y, x + w, y + h, 0x60000000);
            switch (kind) {
                case "flash" -> {
                    g.fill(cx - 10, cy - 10, cx + 10, cy + 10, 0xFFFFFFEE);
                    g.fill(cx - 13, cy - 1, cx + 13, cy + 2, 0xFFFFFFFF);
                    g.fill(cx - 1, cy - 13, cx + 2, cy + 13, 0xFFFFFFFF);
                }
                case "shake" -> {
                    int[] xs = {-12, -6, 0, 6, 12};
                    for (int i = 0; i < xs.length; i++) g.fill(cx + xs[i] - 1, cy + (i % 2 == 0 ? -7 : 5), cx + xs[i] + 2, cy + (i % 2 == 0 ? -1 : 11), 0xFFFF6B6B);
                }
                default -> {
                    int[][] dots = {{-10, 4}, {-4, -6}, {2, 8}, {6, -2}, {11, 6}, {-1, 0}};
                    for (int[] d : dots) g.fill(cx + d[0], cy + d[1], cx + d[0] + 3, cy + d[1] + 3, 0xFFFF9F5A);
                }
            }
        };
    }

    public static ChoiceScreen.Icon color(int rgb) {
        return (g, x, y, w, h) -> {
            g.fill(x + 2, y + 2, x + w - 2, y + h - 2, 0xFF000000);
            g.fill(x + 3, y + 3, x + w - 3, y + h - 3, 0xFF000000 | (rgb & 0xFFFFFF));
        };
    }

    // ------------------------------------------------------------ cuerpo y huesos
    /** Muneco de frente. Si bone no es null se resalta ese hueso. armWidth: 3 = brazos finos, 4 = anchos. */
    public static ChoiceScreen.Icon body(String bone, int armWidth) {
        return (g, x, y, w, h) -> {
            double u = (h - 4) / 32.0;
            int cx = x + w / 2, top = y + 2;
            int gray = 0xFF7A7A7A, hi = 0xFFFFE066;
            // {hueso, x, y, ancho, alto} en unidades de pixel del modelo (x desde el centro)
            Object[][] parts = {
                    {"head", -4, 0, 8, 8}, {"torso", -4, 8, 8, 12},
                    {"right_arm", -4 - armWidth, 8, armWidth, 12}, {"left_arm", 4, 8, armWidth, 12},
                    {"right_leg", -4, 20, 4, 12}, {"left_leg", 0, 20, 4, 12}};
            for (Object[] p : parts) {
                int x0 = cx + (int) Math.round((int) p[1] * u), y0 = top + (int) Math.round((int) p[2] * u);
                int x1 = cx + (int) Math.round(((int) p[1] + (int) p[3]) * u), y1 = top + (int) Math.round(((int) p[2] + (int) p[4]) * u);
                boolean on = p[0].equals(bone);
                g.fill(x0, y0, x1, y1, on ? hi : gray);
                border(g, x0, y0, Math.max(2, x1 - x0), Math.max(2, y1 - y0), 0xFF222222);
            }
        };
    }

    // ------------------------------------------------------------ caras (skins y actores)
    private static int[] skinFace(String name) {
        if (SKIN_FACES.containsKey(name)) return SKIN_FACES.get(name);
        int[] pixels = null;
        try {
            var resource = Minecraft.getInstance().getResourceManager()
                    .getResource(Identifier.fromNamespaceAndPath("enzoland-5-mod", "textures/npc/" + name + ".png"));
            if (resource.isPresent()) {
                try (InputStream in = resource.get().open(); NativeImage image = NativeImage.read(in)) {
                    int k = Math.max(1, image.getWidth() / 64);
                    pixels = new int[64];
                    for (int yy = 0; yy < 8; yy++) {
                        for (int xx = 0; xx < 8; xx++) {
                            int base = image.getPixel((8 + xx) * k, (8 + yy) * k);
                            int hat = image.getPixel((40 + xx) * k, (8 + yy) * k);
                            pixels[yy * 8 + xx] = ((hat >>> 24) & 255) > 0 ? hat : base;
                        }
                    }
                }
            }
        } catch (Exception ignored) { }
        SKIN_FACES.put(name, pixels);
        return pixels;
    }

    private static void drawFace(GuiGraphics g, int[] pixels, int n, int x, int y, int w, int h) {
        int cell = Math.max(1, Math.min(w, h) / n);
        int size = cell * n;
        int ox = x + (w - size) / 2, oy = y + (h - size) / 2;
        for (int yy = 0; yy < n; yy++) {
            for (int xx = 0; xx < n; xx++) {
                int c = pixels[yy * n + xx];
                g.fill(ox + xx * cell, oy + yy * cell, ox + (xx + 1) * cell, oy + (yy + 1) * cell,
                        ((c >>> 24) & 255) == 0 ? 0xFF303030 : (0xFF000000 | (c & 0xFFFFFF)));
            }
        }
    }

    /** Cara de una skin de NPC de la carpeta textures/npc. */
    public static ChoiceScreen.Icon npcSkin(String name) {
        return (g, x, y, w, h) -> {
            int[] face = skinFace(name);
            if (face != null) drawFace(g, face, 8, x, y, w, h);
            else text("?").draw(g, x, y, w, h);
        };
    }

    /** Cara del actor de la escena (la skin que tiene puesta). */
    public static ChoiceScreen.Icon actorFace(String actorId) {
        return (g, x, y, w, h) -> {
            CinematicPlayer.FaceData face = CinematicPlayer.loadFace(actorId);
            if (face != null) drawFace(g, face.pixels(), face.size(), x, y, w, h);
            else text(actorId.length() > 3 ? actorId.substring(0, 3) : actorId).draw(g, x, y, w, h);
        };
    }

    // ------------------------------------------------------------ ojos
    /** Ojo dibujado: look = frente, izquierda, derecha, arriba, abajo o camara; lids = open, half, closed. */
    public static ChoiceScreen.Icon eye(String look, String lids) {
        return (g, x, y, w, h) -> {
            int ew = Math.min(w - 6, 34), eh = Math.min(h - 4, 18);
            int ex = x + (w - ew) / 2, ey = y + (h - eh) / 2;
            g.fill(ex, ey, ex + ew, ey + eh, 0xFFF0F0F0);
            border(g, ex, ey, ew, eh, 0xFF222222);
            int px = 0, py = 0;
            switch (look) {
                case "left" -> px = -ew / 4;
                case "right" -> px = ew / 4;
                case "up" -> py = -eh / 4;
                case "down" -> py = eh / 4;
                default -> { }
            }
            int ps = Math.max(4, eh / 2);
            int pcx = ex + ew / 2 + px - ps / 2, pcy = ey + eh / 2 + py - ps / 2;
            g.fill(pcx, pcy, pcx + ps, pcy + ps, 0xFF202040);
            if (look.equals("camera")) { // un puntito brillante: mira a la camara
                g.fill(pcx + 1, pcy + 1, pcx + 3, pcy + 3, 0xFFFFFFFF);
                g.fill(ex + ew / 2 - 1, ey - 3, ex + ew / 2 + 2, ey - 1, 0xFFFFE066);
            }
            int cover = lids.equals("closed") ? eh : (lids.equals("half") ? eh / 2 : 0);
            if (cover > 0) {
                g.fill(ex, ey, ex + ew, ey + cover, 0xFFC8946A);
                g.fill(ex, ey + cover - 1, ex + ew, ey + cover, 0xFF7A5232);
            }
        };
    }

    // ------------------------------------------------------------ suavizado de la camara
    private static double easeValue(String type, double u) {
        return switch (type) {
            case "smooth" -> u * u * (3 - 2 * u);
            case "in" -> u * u;
            case "out" -> 1 - (1 - u) * (1 - u);
            default -> u;
        };
    }

    public static ChoiceScreen.Icon ease(String type) {
        return (g, x, y, w, h) -> {
            g.fill(x, y, x + w, y + h, 0x60000000);
            int ax = x + 5, ay = y + 4, aw = w - 10, ah = h - 8;
            g.fill(ax, ay + ah, ax + aw, ay + ah + 1, 0xFF555555);
            g.fill(ax, ay, ax + 1, ay + ah + 1, 0xFF555555);
            for (int i = 0; i <= 24; i++) {
                double u = i / 24.0;
                int px = ax + (int) Math.round(u * aw), py = ay + ah - (int) Math.round(easeValue(type, u) * ah);
                g.fill(px, py, px + 2, py + 2, 0xFFFFD27F);
            }
        };
    }

    // ------------------------------------------------------------ sonidos
    public static ChoiceScreen.Icon sound(String id) {
        boolean music = id.contains(":music."), dialog = id.contains(":dialog.");
        int color = music ? 0xFFFFB347 : (dialog ? 0xFF7BE0A4 : 0xFF4FC3F7);
        String tag = music ? "MUSICA" : (dialog ? "VOZ" : "EFECTO");
        return (g, x, y, w, h) -> {
            var font = Minecraft.getInstance().font;
            g.fill(x, y, x + 3, y + h, color);
            g.drawString(font, tag, x + 8, y + (h - 8) / 2, color, true);
        };
    }
}