package com.example.client.gui;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.HashSet;

/**
 * Datos del bestiario (lado cliente).
 *
 * GANCHO DE DESBLOQUEO (futuro):
 *  - El plugin (o una mision, o un encuentro en el mundo) decide QUE se desbloquea.
 *  - Cuando eso pase, el cliente debe llamar a {@link #unlock(String)} (uno nuevo)
 *    o a {@link #setUnlocked(Collection)} (sincronizacion completa al conectarse).
 *  - Lo natural es un payload S2C (ej. BestiaryUnlockPayload) cuyo receiver llame a estos metodos.
 *  - {@link #setOnUnlock(Consumer)} queda listo para la animacion dorada de "nueva entrada"
 *    (librodesbloqueocasilla*.png).
 */
public final class BestiaryData {

    /** Mientras no exista la logica real, todo aparece desbloqueado para poder probar la UI. */
    public static final boolean DEV_UNLOCK_ALL = false;

    public record Entry(String id, String name, String description) {}

    /** Orden fijo de la lista. Los ids son los que usara el plugin. Textos = placeholder. */
    private static final List<Entry> ENTRIES = new ArrayList<>(List.of(
            new Entry("zombie", "Zombie", "Cadaver reanimado que vaga sin rumbo. Ataca en grupo y no soporta la luz del sol. Su lentitud engana: rodeado, es peligroso. Placeholder para probar el scroll del panel derecho, con varias lineas de texto."),
            new Entry("skeleton", "Esqueleto", "Arquero de huesos que acecha de lejos. Mantene la distancia corta y usa cobertura."),
            new Entry("creeper", "Creeper", "Se acerca en silencio y estalla al estar cerca. Un golpe a tiempo lo detiene."),
            new Entry("spider", "Arana", "Trepa muros y ataca desde las alturas. Es mas agresiva de noche."),
            new Entry("slime", "Slime", "Masa gelatinosa que se divide al ser herida."),
            new Entry("witch", "Bruja", "Lanza pociones a distancia y se cura sola."),
            new Entry("enderman", "Enderman", "Se teletransporta. Nunca lo mires a los ojos."),
            new Entry("drowned", "Ahogado", "Habita aguas profundas y arrastra a quien se acerque."),
            new Entry("phantom", "Fantasma", "Ronda el cielo cuando no se descansa."),
            new Entry("pillager", "Saqueador", "Avanzadilla armada de ballesta que patrulla en grupos.")
    ));

    private static final Set<String> UNLOCKED = new LinkedHashSet<>();
    /** Entradas desbloqueadas que el jugador todavia no vio (coronita amarilla). */
    private static final Set<String> NEW_ENTRIES = new HashSet<>();

    public static boolean isNew(String id) { return NEW_ENTRIES.contains(id); }

    /** @return true si la entrada era "nueva" y dejo de serlo (hay que avisarle al plugin). */
    public static boolean markSeen(String id) { return NEW_ENTRIES.remove(id); }

    public static int totalCount() { return ENTRIES.size(); }

    public static int unlockedCount() {
        int n = 0;
        for (Entry e : ENTRIES) if (isUnlocked(e.id())) n++;
        return n;
    }
    private static Consumer<Entry> onUnlock = e -> {};

    private BestiaryData() {}

    public static List<Entry> entries() { return ENTRIES; }

    public static boolean isUnlocked(String id) {
        return DEV_UNLOCK_ALL || UNLOCKED.contains(id);
    }

    /** Llamar cuando el plugin/mision/encuentro desbloquea una criatura. */
    public static void unlock(String id) {
        if (UNLOCKED.add(id)) {
            NEW_ENTRIES.add(id);
            ENTRIES.stream().filter(e -> e.id().equals(id)).findFirst().ifPresent(onUnlock);
        }
    }

    /** Sincronizacion completa (al conectarse). newIds = entradas desbloqueadas que siguen sin ver. */
    public static void setUnlocked(Collection<String> ids, Collection<String> newIds) {
        UNLOCKED.clear();
        UNLOCKED.addAll(ids);
        NEW_ENTRIES.clear();
        for (String id : newIds) {
            if (UNLOCKED.contains(id)) NEW_ENTRIES.add(id);
        }
    }

    public static void setOnUnlock(Consumer<Entry> callback) {
        onUnlock = callback == null ? e -> {} : callback;
    }
}