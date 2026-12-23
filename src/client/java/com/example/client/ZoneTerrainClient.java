package com.example.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

public final class ZoneTerrainClient {

    // Mismo orden que materialToIndex en TerrainRenderer.java (plugin) - no cambiar uno sin el otro.
    private static final int[] PALETTE = {
            0xFF7F7F7F, // 0 generico/desconocido
            0xFF7CBD6B, // 1 pasto
            0xFF8B6B4A, // 2 tierra
            0xFF8E8E8E, // 3 piedra
            0xFFDCD3A0, // 4 arena
            0xFF3B5DC9, // 5 agua
            0xFFF0F0F0, // 6 nieve
            0xFF4E7A3D, // 7 hojas
            0xFF9C7A4A, // 8 madera
            0xFF9C9C9C, // 9 grava
            0xFFA8D8EF, // 10 hielo
            0xFFE0631B, // 11 lava
            0xFF6B2A2A, // 12 netherrack
            0xFFDFE0A8, // 13 piedra del end
            0xFFB06A4A, // 14 terracota
            0xFF6B4A2A  // 15 tierra de cultivo
    };

    private static final Map<String, Identifier> TEXTURES = new HashMap<>();

    private ZoneTerrainClient() {}

    public static void apply(String zoneId, String sizeStr, String base64Data) {
        try {
            String[] wh = sizeStr.split("x");
            int w = Integer.parseInt(wh[0]);
            int h = Integer.parseInt(wh[1]);
            byte[] raw = Base64.getDecoder().decode(base64Data);
            int pixelCount = w * h;
            if (raw.length < pixelCount * 4) return;

            NativeImage image = new NativeImage(w, h, false);
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int p = y * w + x;
                    int packed = raw[p] & 0xFF;
                    int idx = packed & 0x0F;
                    int shade = (packed >> 4) & 0x0F;
                    float tr = (raw[pixelCount + p] & 0xFF) / 100f;
                    float tg = (raw[pixelCount * 2 + p] & 0xFF) / 100f;
                    float tb = (raw[pixelCount * 3 + p] & 0xFF) / 100f;

                    int argb = PALETTE[Math.min(idx, PALETTE.length - 1)];
                    argb = tint(argb, tr, tg, tb);
                    argb = applyShade(argb, shade);
                    image.setPixel(x, y, argb);
                }
            }

            Identifier id = Identifier.fromNamespaceAndPath("enzoland5-dynamic", "zone_terrain_" + zoneId.toLowerCase());
            DynamicTexture texture = new DynamicTexture(() -> "zone_terrain_" + zoneId, image);
            Minecraft.getInstance().getTextureManager().register(id, texture);
            TEXTURES.put(zoneId, id);
        } catch (Exception e) {
            System.out.println("[DEBUG] No se pudo aplicar el terreno de " + zoneId + ": " + e.getMessage());
        }
    }

    /** NativeImage guarda los colores como ABGR, no ARGB, asi que hay que invertir R y B. */
    private static int toNativeImageColor(int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int gr = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        return (a << 24) | (b << 16) | (gr << 8) | r;
    }

    private static int applyShade(int argb, int shade) {
        float mult = switch (shade) {
            case 0 -> 0.70f; // mas bajo que el vecino
            case 2 -> 1.15f; // mas alto que el vecino
            default -> 0.88f; // altura igual
        };
        int a = (argb >>> 24) & 0xFF;
        int r = clamp((int) (((argb >>> 16) & 0xFF) * mult));
        int g = clamp((int) (((argb >>> 8) & 0xFF) * mult));
        int b = clamp((int) ((argb & 0xFF) * mult));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int tint(int argb, float tr, float tg, float tb) {
        int a = (argb >>> 24) & 0xFF;
        int r = clamp((int) (((argb >>> 16) & 0xFF) * tr));
        int g = clamp((int) (((argb >>> 8) & 0xFF) * tg));
        int b = clamp((int) ((argb & 0xFF) * tb));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int clamp(int v) { return Math.max(0, Math.min(255, v)); }

    public static Identifier textureFor(String zoneId) { return TEXTURES.get(zoneId); }
}