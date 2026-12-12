package com.urgences.modele;

/**
 * Rôles soumis au secret médical et autorisés à lire le dossier médical :
 * infirmiers et médecins. Ni l'agent d'accueil ni l'administrateur n'en font partie.
 */
public interface Soignant {
    long getId();
}
