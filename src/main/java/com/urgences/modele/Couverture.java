package com.urgences.modele;

/**
 * Couverture médicale du patient (Maroc).
 * L'AMO Tadamon a remplacé le RAMED le 1er décembre 2022.
 */
public enum Couverture {
    AMO_CNSS("AMO CNSS (salarié du privé)"),
    AMO_TNS("AMO travailleur indépendant"),
    AMO_CNOPS("AMO CNOPS (fonctionnaire)"),
    AMO_TADAMON("AMO Tadamon (ex-RAMED)"),
    AMO_ACHAMIL("AMO Achamil"),
    ASSURANCE_PRIVEE("Assurance privée"),
    AUCUNE("Sans couverture");

    private final String libelle;

    Couverture(String libelle) {
        this.libelle = libelle;
    }

    public String getLibelle() {
        return libelle;
    }
}
