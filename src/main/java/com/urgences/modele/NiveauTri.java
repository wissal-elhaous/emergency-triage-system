package com.urgences.modele;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Niveaux de l'échelle de tri de Manchester.
 * Chaque niveau porte une couleur et un délai maximal de prise en charge.
 */
public enum NiveauTri {
    ROUGE (1, "Rouge",  "Immédiat",    0),
    ORANGE(2, "Orange", "Très urgent", 10),
    JAUNE (3, "Jaune",  "Urgent",      60),
    VERT  (4, "Vert",   "Standard",    120),
    BLEU  (5, "Bleu",   "Non urgent",  240);

    private final int niveau;
    private final String couleur;
    private final String libelle;
    private final Duration delaiMax;

    NiveauTri(int niveau, String couleur, String libelle, int delaiMinutes) {
        this.niveau = niveau;
        this.couleur = couleur;
        this.libelle = libelle;
        this.delaiMax = Duration.ofMinutes(delaiMinutes);
    }

    public int getNiveau()         { return niveau; }
    public String getCouleur()     { return couleur; }
    public String getLibelle()     { return libelle; }
    public Duration getDelaiMax()  { return delaiMax; }

    /** Un patient rouge doit être pris en charge sans attendre. */
    public boolean estImmediat()   { return this == ROUGE; }

    /** Heure limite de prise en charge : arrivée + délai maximal du niveau. */
    public LocalDateTime echeance(LocalDateTime arrivee) {
        return arrivee.plus(delaiMax);
    }

    /** Retrouve le niveau à partir de son numéro (1 à 5), tel que stocké en base. */
    public static NiveauTri depuisNiveau(int n) {
        for (NiveauTri t : values()) {
            if (t.niveau == n) {
                return t;
            }
        }
        throw new IllegalArgumentException("Niveau de tri inconnu : " + n);
    }
}
