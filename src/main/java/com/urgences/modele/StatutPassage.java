package com.urgences.modele;

/**
 * Étapes d'un passage aux urgences :
 * ATTENTE_TRI -> EN_ATTENTE -> EN_SOINS -> TERMINE.
 */
public enum StatutPassage {
    ATTENTE_TRI,
    EN_ATTENTE,
    EN_SOINS,
    TERMINE
}
