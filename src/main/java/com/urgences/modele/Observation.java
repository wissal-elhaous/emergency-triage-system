package com.urgences.modele;

import java.time.LocalDateTime;

/** Note d'un médecin dans le dossier d'un passage (examen, hypothèse, conduite à tenir). */
public record Observation(long id, long passageId, long medecinId, LocalDateTime date, String texte) {

    public Observation {
        if (texte == null || texte.isBlank()) {
            throw new IllegalArgumentException("Une observation ne peut pas être vide");
        }
        texte = texte.strip();
    }
}
