package com.urgences.client;

/** L'utilisateur connecté, tel que renvoyé par CONNEXION. */
public record Session(long id, String role, String nom, String prenom) {

    public String nomComplet() {
        return prenom + " " + nom;
    }
}
