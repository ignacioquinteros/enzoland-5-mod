package com.example.client;

import java.util.HashMap;
import java.util.Map;

/** Cinematicas que el servidor manda por partes: se arman aca y CinematicPlayer las usa antes que los archivos locales. */
public final class CinematicCache {

    private static final Map<String, String> JSON = new HashMap<>();
    private static final Map<String, String[]> PARTS = new HashMap<>();

    private CinematicCache() {}

    public static void addChunk(String id, int index, int total, String chunk) {
        if (total <= 0 || index < 0 || index >= total) return;
        String[] parts = PARTS.get(id);
        if (parts == null || parts.length != total) {
            parts = new String[total];
            PARTS.put(id, parts);
        }
        parts[index] = chunk;
        for (String part : parts) if (part == null) return; // faltan partes todavia
        JSON.put(id, String.join("", parts));
        PARTS.remove(id);
    }

    public static String get(String id) { return JSON.get(id); }

    public static void clear() {
        JSON.clear();
        PARTS.clear();
    }
}