package com.urgences.modele;

public class Infirmier extends Utilisateur implements Soignant, PeutEnregistrerArrivee {

    public Infirmier(long id, String login, String hashMdp, String sel,
              String nom, String prenom, boolean actif) {
        super(id, login, hashMdp, sel, nom, prenom, actif);
    }

    @Override
    public Role getRole() {
        return Role.INFIRMIER;
    }
}
