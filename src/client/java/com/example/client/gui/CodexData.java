package com.example.client.gui;

import java.util.*;
import java.util.function.BiConsumer;

public final class CodexData {

    public record Entry(String id, String name, String description) {}

    public static final boolean DEV_UNLOCK_ALL = false; // apagar cuando probemos el desbloqueo real

    private static final Map<CodexCategory, List<Entry>> ENTRIES = new EnumMap<>(CodexCategory.class);
    private static final Map<CodexCategory, Set<String>> UNLOCKED = new EnumMap<>(CodexCategory.class);
    private static final Map<CodexCategory, Set<String>> NEW_ENTRIES = new EnumMap<>(CodexCategory.class);
    private static BiConsumer<CodexCategory, Entry> onUnlock = (c, e) -> {};

    static {
        ENTRIES.put(CodexCategory.ZONAS, List.of(
                new Entry("bosque_susurrante", "Bosque Susurrante", "Placeholder: primer bosque explorable del modo historia."),
                new Entry("ciudad_principal", "Ciudad Principal", "Placeholder: hub central del servidor."),
                new Entry("pantano_gris", "Pantano Gris", "Placeholder: zona pantanosa al sur.")
        ));
        ENTRIES.put(CodexCategory.CONOCIMIENTO, List.of(
                new Entry("runa_antigua", "Runa Antigua", "Placeholder: lore encontrado en una runa."),
                new Entry("carta_perdida", "Carta Perdida", "Placeholder: lore de una carta encontrada.")
        ));
        ENTRIES.put(CodexCategory.ALIADOS, List.of(
                new Entry("herrero_dorn", "Dorn el Herrero", "Placeholder: NPC herrero de la ciudad principal."),
                new Entry("guia_elin", "Elin la Guia", "Placeholder: NPC que acompana al inicio de la historia.")
        ));
        ENTRIES.put(CodexCategory.ADVERSARIOS, List.of(
                new Entry("capitan_negro", "Capitan Negro", "Placeholder: rival recurrente del modo historia."),
                new Entry("bruja_cenizas", "Bruja de las Cenizas", "Placeholder: antagonista de un capitulo.")
        ));
        for (CodexCategory c : CodexCategory.values()) {
            ENTRIES.putIfAbsent(c, List.of());
            UNLOCKED.put(c, new LinkedHashSet<>());
            NEW_ENTRIES.put(c, new HashSet<>());
        }
    }

    private CodexData() {}

    public static List<Entry> entries(CodexCategory c) { return ENTRIES.getOrDefault(c, List.of()); }

    public static boolean isUnlocked(CodexCategory c, String id) {
        return DEV_UNLOCK_ALL || UNLOCKED.get(c).contains(id);
    }

    public static boolean isNew(CodexCategory c, String id) { return NEW_ENTRIES.get(c).contains(id); }

    public static boolean markSeen(CodexCategory c, String id) { return NEW_ENTRIES.get(c).remove(id); }

    public static void unlock(CodexCategory c, String id) {
        if (UNLOCKED.get(c).add(id)) {
            NEW_ENTRIES.get(c).add(id);
            entries(c).stream().filter(e -> e.id().equals(id)).findFirst()
                    .ifPresent(e -> onUnlock.accept(c, e));
        }
    }

    public static void setUnlocked(CodexCategory c, Collection<String> ids, Collection<String> newIds) {
        Set<String> u = UNLOCKED.get(c);
        u.clear();
        u.addAll(ids);
        Set<String> n = NEW_ENTRIES.get(c);
        n.clear();
        for (String id : newIds) if (u.contains(id)) n.add(id);
    }

    public static int totalCount(CodexCategory c) { return entries(c).size(); }

    public static int unlockedCount(CodexCategory c) {
        int n = 0;
        for (Entry e : entries(c)) if (isUnlocked(c, e.id())) n++;
        return n;
    }

    public static int totalOverallCount() {
        int n = 0;
        for (CodexCategory c : CodexCategory.values()) n += totalCount(c);
        return n;
    }

    public static int unlockedOverallCount() {
        int n = 0;
        for (CodexCategory c : CodexCategory.values()) n += unlockedCount(c);
        return n;
    }

    public static void setOnUnlock(BiConsumer<CodexCategory, Entry> callback) {
        onUnlock = callback == null ? (c, e) -> {} : callback;
    }
}