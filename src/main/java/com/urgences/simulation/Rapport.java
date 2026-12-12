package com.urgences.simulation;

import java.util.Locale;

/** Bilan d'une simulation. Les latences sont les temps de réponse du serveur, en millisecondes. */
public record Rapport(int arrivees, int prisesEnCharge, int sorties, int attentesBox, int erreurs,
                      int requetes, double latenceMediane, double latence95, double latenceMax,
                      int fileMax, double dureeSecondes) {

    public double debitRequetesParSeconde() {
        return dureeSecondes == 0 ? 0 : requetes / dureeSecondes;
    }

    public String texte() {
        return String.format(Locale.FRANCE, """
                ===== Bilan de la simulation (%.1f s) =====
                Arrivées enregistrées et triées : %d
                Prises en charge médicales      : %d
                Sorties (passages clôturés)     : %d
                Appels sans box libre           : %d
                File d'attente maximale         : %d patients
                Requêtes envoyées               : %d (%.0f par seconde)
                Temps de réponse du serveur     : médiane %.1f ms, 95 %% < %.1f ms, max %.1f ms
                Erreurs                         : %d
                """, dureeSecondes, arrivees, prisesEnCharge, sorties, attentesBox, fileMax,
                requetes, debitRequetesParSeconde(), latenceMediane, latence95, latenceMax, erreurs);
    }
}
