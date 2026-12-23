package com.example.client;

import java.util.*;

public final class PortalClientState {

    public static class Portal {
        public final String id, world;
        public final double x, y, z;
        public final float yaw;
        public final boolean unlocked;

        Portal(String id, String world, double x, double y, double z, float yaw, boolean unlocked) {
            this.id = id; this.world = world; this.x = x; this.y = y; this.z = z;
            this.yaw = yaw; this.unlocked = unlocked;
        }
    }

    private static final Map<String, Portal> PORTALS = new LinkedHashMap<>();

    private PortalClientState() {}

    public static void apply(String data) {
        PORTALS.clear();
        if (data.isEmpty()) return;
        for (String part : data.split(";")) {
            String[] f = part.split(":", -1);
            if (f.length < 7) continue;
            PORTALS.put(f[0], new Portal(f[0], f[1],
                    Double.parseDouble(f[2]), Double.parseDouble(f[3]), Double.parseDouble(f[4]),
                    Float.parseFloat(f[5]), f[6].equals("1")));
        }
    }

    public static Collection<Portal> all() { return PORTALS.values(); }
    public static Portal get(String id) { return PORTALS.get(id); }
}