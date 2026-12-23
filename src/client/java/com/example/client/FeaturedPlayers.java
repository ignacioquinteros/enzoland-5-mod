package com.example.client;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.*;

/**
 * Jugadores que SIEMPRE deben aparecer en los rosters de pickup, esten conectados o no.
 * Agregá o sacá nombres de la lista de aca abajo.
 */
public final class FeaturedPlayers {

    private static final Set<String> NAMES = new LinkedHashSet<>(List.of(
            "KNose_"
            // "OtroNombre",
    ));

    private static final Map<String, UUID> RESOLVED_UUID = new HashMap<>();
    private static final Map<UUID, PlayerSkin> SKIN_CACHE = new HashMap<>();

    private FeaturedPlayers() {}

    /** Llamar una vez por tick con los jugadores conectados, para ir cacheando sus datos. */
    public static void update(Iterable<? extends AbstractClientPlayer> onlinePlayers) {
        for (AbstractClientPlayer p : onlinePlayers) {
            SKIN_CACHE.put(p.getUUID(), p.getSkin()); // cachea a CUALQUIER jugador visto, para el mapa y el pickup

            String name = p.getScoreboardName();
            for (String featured : NAMES) {
                if (featured.equalsIgnoreCase(name)) {
                    RESOLVED_UUID.put(featured, p.getUUID());
                }
            }
        }
    }

    public static Set<String> names() { return NAMES; }
    public static UUID resolvedUuid(String name) { return RESOLVED_UUID.get(name); }
    public static PlayerSkin cachedSkin(UUID uuid) { return SKIN_CACHE.get(uuid); }
}