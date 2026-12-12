package com.urgences.modele;

import java.util.Objects;

/**
 * Utilisateur de l'application. Le rôle est donné par la sous-classe.
 * Le mot de passe n'est jamais conservé : seuls son empreinte PBKDF2 et son sel le sont.
 */
public abstract class Utilisateur {

    private long id;
    private final String login;
    private String hashMdp;
    private String sel;
    private final String nom;
    private final String prenom;
    private boolean actif;

    protected Utilisateur(long id, String login, String hashMdp, String sel,
                          String nom, String prenom, boolean actif) {
        this.id = id;
        this.login = Objects.requireNonNull(login, "login");
        this.hashMdp = hashMdp;
        this.sel = sel;
        this.nom = Objects.requireNonNull(nom, "nom");
        this.prenom = Objects.requireNonNull(prenom, "prenom");
        this.actif = actif;
    }

    /** Crée l'utilisateur de la bonne sous-classe selon son rôle (utile pour les DAO). */
    public static Utilisateur creer(Role role, long id, String login, String hashMdp, String sel,
                                    String nom, String prenom, boolean actif) {
        return switch (role) {
            case AGENT_ACCUEIL -> new AgentAccueil(id, login, hashMdp, sel, nom, prenom, actif);
            case INFIRMIER -> new Infirmier(id, login, hashMdp, sel, nom, prenom, actif);
            case MEDECIN   -> new Medecin(id, login, hashMdp, sel, nom, prenom, actif);
            case ADMIN     -> new Administrateur(id, login, hashMdp, sel, nom, prenom, actif);
        };
    }

    public abstract Role getRole();

    public long getId()          { return id; }
    public void setId(long id)   { this.id = id; }
    public String getLogin()     { return login; }
    public String getHashMdp()   { return hashMdp; }
    public String getSel()       { return sel; }
    public String getNom()       { return nom; }
    public String getPrenom()    { return prenom; }
    public boolean isActif()     { return actif; }
    public void setActif(boolean actif) { this.actif = actif; }

    public void changerMotDePasse(String hashMdp, String sel) {
        this.hashMdp = Objects.requireNonNull(hashMdp);
        this.sel = Objects.requireNonNull(sel);
    }

    public String getNomComplet() { return prenom + " " + nom; }

    @Override
    public String toString() {
        return getRole() + " " + getNomComplet() + " (" + login + ")";
    }
}
