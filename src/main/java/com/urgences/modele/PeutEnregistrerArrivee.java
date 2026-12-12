package com.urgences.modele;

/**
 * Rôles autorisés à enregistrer l'arrivée d'un patient : l'agent d'accueil en temps normal,
 * l'infirmier d'accueil pour une urgence vitale ou en l'absence d'agent.
 * Une méthode qui demande ce type ne peut pas être appelée avec un médecin : le compilateur l'interdit.
 */
public interface PeutEnregistrerArrivee {
    long getId();
}
