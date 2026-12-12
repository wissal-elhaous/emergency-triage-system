package com.urgences.modele;

/** Agent d'accueil administratif : enregistre l'identité et la couverture du patient. */
public class AgentAccueil extends Utilisateur implements PeutEnregistrerArrivee {

    public AgentAccueil(long id, String login, String hashMdp, String sel,
                        String nom, String prenom, boolean actif) {
        super(id, login, hashMdp, sel, nom, prenom, actif);
    }

    @Override
    public Role getRole() {
        return Role.AGENT_ACCUEIL;
    }
}
