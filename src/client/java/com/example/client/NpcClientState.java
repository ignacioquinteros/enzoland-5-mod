package com.example.client;

import java.util.*;

/** Lo que el cliente sabe de los NPCs, segun lo que manda el servidor (NpcListPayload). */
public final class NpcClientState {

    public static class Npc {
        public final UUID uuid;          // UUID de la entidad Mannequin
        public final String id, type;    // id interno del NPC y tipo ("herrero", "niveles", "campesino", "historia")
        public final boolean interactable;

        Npc(UUID uuid, String id, String type, boolean interactable) {
            this.uuid = uuid; this.id = id; this.type = type; this.interactable = interactable;
        }
    }

    private static final Map<UUID, Npc> NPCS = new LinkedHashMap<>();

    private NpcClientState() {}

    public static void apply(String data) {
        NPCS.clear();
        if (data.isEmpty()) return;
        for (String part : data.split(";")) {
            String[] f = part.split(":", -1);
            if (f.length < 4) continue;
            try {
                UUID uuid = UUID.fromString(f[0]);
                NPCS.put(uuid, new Npc(uuid, f[1], f[2], f[3].equals("1")));
            } catch (IllegalArgumentException ignored) {}
        }
    }

    public static Npc get(UUID entityUuid) { return NPCS.get(entityUuid); }
    public static Collection<Npc> all() { return NPCS.values(); }
    public static void clear() { NPCS.clear(); }
}