package com.urgences.modele;

/**
 * Filière de soins vers laquelle l'IOA oriente un patient au moment du tri.
 * Chaque médecin travaille dans une ou plusieurs filières ; un médecin sans filière est polyvalent.
 * Les codes correspondent à la table {@code filiere}.
 */
public enum Filiere {
    MEDECINE("Médecine"),
    TRAUMATOLOGIE("Traumatologie"),
    PEDIATRIE("Pédiatrie"),
    CIRCUIT_COURT("Circuit court");

    private final String libelle;

    Filiere(String libelle) {
        this.libelle = libelle;
    }

    public String getLibelle() {
        return libelle;
    }
}
