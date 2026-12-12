package com.urgences.service;

/**
 * Refus d'une action pour une raison métier (et non une panne).
 * Le code correspond directement au code d'erreur du protocole réseau.
 */
public class ErreurMetier extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public enum Code {
        NON_AUTHENTIFIE,
        INTROUVABLE,
        ETAT_INVALIDE,
        AUCUN_PATIENT,
        AUCUN_BOX,
        INTERDIT,
        IDENTIFIANTS_INVALIDES,
        DEJA_EXISTANT,
        REQUETE_INVALIDE
    }

    private final Code code;

    public ErreurMetier(Code code, String message) {
        super(message);
        this.code = code;
    }

    public Code getCode() {
        return code;
    }
}
