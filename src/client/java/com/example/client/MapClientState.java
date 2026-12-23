package com.example.client;

import java.util.*;

public final class MapClientState {

    public static class PlayerPos {
        public final UUID uuid;
        public final String name, world;
        public final double x, z;
        PlayerPos(UUID uuid, String name, String world, double x, double z) {
            this.uuid = uuid; this.name = name; this.world = world; this.x = x; this.z = z;
        }
    }

    public static class Zone {
        public final String id, world;
        public final double minX, minZ, maxX, maxZ;
        Zone(String id, String world, double minX, double minZ, double maxX, double maxZ) {
            this.id = id; this.world = world;
            this.minX = minX; this.minZ = minZ; this.maxX = maxX; this.maxZ = maxZ;
        }
    }

    private static final Map<UUID, PlayerPos> POSITIONS = new LinkedHashMap<>();
    private static final Map<String, Zone> ZONES = new LinkedHashMap<>();

    private MapClientState() {}

    public static void applyPositions(String data) {
        POSITIONS.clear();
        if (data.isEmpty()) return;
        for (String part : data.split(";")) {
            String[] f = part.split(":", -1);
            if (f.length < 5) continue;
            try {
                UUID uuid = UUID.fromString(f[0]);
                POSITIONS.put(uuid, new PlayerPos(uuid, f[1], f[2],
                        Double.parseDouble(f[3]), Double.parseDouble(f[4])));
            } catch (IllegalArgumentException ignored) {}
        }
    }

    public static void applyZones(String data) {
        ZONES.clear();
        if (data.isEmpty()) return;
        for (String part : data.split(";")) {
            String[] f = part.split(":", -1);
            if (f.length < 6) continue;
            Zone z = new Zone(f[0], f[1],
                    Double.parseDouble(f[2]), Double.parseDouble(f[3]),
                    Double.parseDouble(f[4]), Double.parseDouble(f[5]));
            ZONES.put(z.id, z);
        }
    }

    public static Collection<PlayerPos> positions() { return POSITIONS.values(); }
    public static Collection<Zone> zones() { return ZONES.values(); }
}