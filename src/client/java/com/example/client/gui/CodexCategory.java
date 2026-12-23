package com.example.client.gui;

public enum CodexCategory {
    RECURSOS("Recursos", false),
    ALIADOS("Aliados", true),
    ADVERSARIOS("Adversarios", true),
    CONOCIMIENTO("Conocimiento", true),
    ZONAS("Zonas", true),
    LOGROS("Logros", false),
    OBJETIVOS_PARALELOS("Objetivos paralelos", false),
    HISTORIA_PRINCIPAL("Historia principal", false);

    public final String label;
    public final boolean implemented; // false = todavia sin datos reales, muestra "Proximamente"

    CodexCategory(String label, boolean implemented) {
        this.label = label;
        this.implemented = implemented;
    }
}