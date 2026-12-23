package com.example.client;

import java.util.*;

public final class PickupClientState {

    public static class Instance {
        public final String id, itemDefId, world;
        public final double x, y, z;
        public final Set<UUID> collected = new LinkedHashSet<>();

        Instance(String id, String itemDefId, String world, double x, double y, double z) {
            this.id = id; this.itemDefId = itemDefId; this.world = world;
            this.x = x; this.y = y; this.z = z;
        }
    }

    private static final Map<String, Instance> INSTANCES = new LinkedHashMap<>();

    private PickupClientState() {}

    public static Collection<Instance> all() { return INSTANCES.values(); }

    public static void applySync(String data) {
        INSTANCES.clear();
        if (data.isEmpty()) return;
        for (String part : data.split(";")) {
            String[] f = part.split(":", -1);
            if (f.length < 6) continue;
            Instance inst = new Instance(f[0], f[1], f[2],
                    Double.parseDouble(f[3]), Double.parseDouble(f[4]), Double.parseDouble(f[5]));
            if (f.length > 6 && !f[6].isEmpty()) {
                for (String u : f[6].split(",")) {
                    try { inst.collected.add(UUID.fromString(u)); } catch (IllegalArgumentException ignored) {}
                }
            }
            INSTANCES.put(inst.id, inst);
        }
    }

    public static void applyCollected(String instanceId, String uuid) {
        Instance inst = INSTANCES.get(instanceId);
        if (inst == null) return;
        try { inst.collected.add(UUID.fromString(uuid)); } catch (IllegalArgumentException ignored) {}
    }

    public static boolean isCollectedBy(Instance inst, UUID player) {
        return inst.collected.contains(player);
    }
}