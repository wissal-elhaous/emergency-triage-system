package com.urgences.modele;

import java.time.LocalDateTime;

/**
 * Une évaluation (tri ou re-tri) faite par l'infirmier d'accueil, avec les constantes relevées.
 * Immuable : c'est un historique.
 */
public record EvaluationTri(long id, long passageId, long infirmierId, NiveauTri niveau,
                            LocalDateTime date, String commentaire, Constantes constantes) {

    public EvaluationTri {
        constantes = constantes == null ? Constantes.AUCUNE : constantes;
    }

    /** Évaluation sans constantes (tri rapide). */
    public EvaluationTri(long id, long passageId, long infirmierId, NiveauTri niveau,
                         LocalDateTime date, String commentaire) {
        this(id, passageId, infirmierId, niveau, date, commentaire, Constantes.AUCUNE);
    }
}
