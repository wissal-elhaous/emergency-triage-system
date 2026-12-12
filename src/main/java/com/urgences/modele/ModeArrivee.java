package com.urgences.modele;

/** Comment le patient est arrivé aux urgences. */
public enum ModeArrivee {
    MOYENS_PERSONNELS("Moyens personnels"),
    AMBULANCE("Ambulance"),
    SAMU("SAMU"),
    PROTECTION_CIVILE("Protection civile"),
    FORCES_ORDRE("Police ou gendarmerie");

    private final String libelle;

    ModeArrivee(String libelle) {
        this.libelle = libelle;
    }

    public String getLibelle() {
        return libelle;
    }
}
