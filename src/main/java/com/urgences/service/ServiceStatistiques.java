package com.urgences.service;

import com.urgences.dao.BaseDeDonnees;
import com.urgences.dao.PassageDao;
import com.urgences.modele.Ccmu;
import com.urgences.modele.Filiere;
import com.urgences.modele.StatutPassage;
import com.urgences.modele.NiveauTri;
import com.urgences.modele.Passage;

import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Indicateurs d'activité d'une journée. Les passages du jour sont lus en une requête,
 * puis agrégés en Java en un seul parcours : O(n).
 */
public class ServiceStatistiques {

    private final BaseDeDonnees bdd;
    private final PassageDao passageDao = new PassageDao();

    public ServiceStatistiques(BaseDeDonnees bdd) {
        this.bdd = bdd;
    }

    private List<Passage> passagesDuJour(LocalDate jour) throws SQLException {
        return bdd.lire(c -> passageDao.trouverArrivesEntre(c, jour.atStartOfDay(), jour.plusDays(1).atStartOfDay()));
    }

    /** Une ligne par niveau de tri, du rouge au bleu. */
    public List<StatistiqueNiveau> parNiveau(LocalDate jour) throws SQLException {
        int[] nombre = new int[NiveauTri.values().length];
        long[] attenteTotaleSecondes = new long[nombre.length];
        int[] dansLesDelais = new int[nombre.length];

        for (Passage p : passagesDuJour(jour)) {
            if (p.getNiveauTri() == null || p.getDatePriseEnCharge() == null) {
                continue;                       // pas encore vu par un médecin
            }
            int i = p.getNiveauTri().ordinal();
            nombre[i]++;
            attenteTotaleSecondes[i] += Duration.between(p.getDateArrivee(), p.getDatePriseEnCharge()).getSeconds();
            if (!p.getDatePriseEnCharge().isAfter(p.getEcheance())) {
                dansLesDelais[i]++;
            }
        }

        List<StatistiqueNiveau> resultat = new ArrayList<>();
        for (NiveauTri n : NiveauTri.values()) {
            int i = n.ordinal();
            Duration moyenne = nombre[i] == 0 ? Duration.ZERO : Duration.ofSeconds(attenteTotaleSecondes[i] / nombre[i]);
            double taux = nombre[i] == 0 ? 0 : (double) dansLesDelais[i] / nombre[i];
            resultat.add(new StatistiqueNiveau(n, nombre[i], moyenne, taux));
        }
        return resultat;
    }

    /** Une ligne par filière de soins : orientés, en attente, pris en charge, attente, délais. */
    public List<StatistiqueFiliere> parFiliere(LocalDate jour) throws SQLException {
        int n = Filiere.values().length;
        int[] orientes = new int[n];
        int[] enAttente = new int[n];
        int[] prisEnCharge = new int[n];
        long[] attenteTotaleSecondes = new long[n];
        int[] dansLesDelais = new int[n];

        for (Passage p : passagesDuJour(jour)) {
            if (p.getFiliere() == null) {
                continue;                       // pas encore trié
            }
            int i = p.getFiliere().ordinal();
            orientes[i]++;
            if (p.getStatut() == StatutPassage.EN_ATTENTE) {
                enAttente[i]++;
            }
            if (p.getDatePriseEnCharge() != null) {
                prisEnCharge[i]++;
                attenteTotaleSecondes[i] += Duration.between(p.getDateArrivee(), p.getDatePriseEnCharge()).getSeconds();
                if (!p.getDatePriseEnCharge().isAfter(p.getEcheance())) {
                    dansLesDelais[i]++;
                }
            }
        }

        List<StatistiqueFiliere> resultat = new ArrayList<>();
        for (Filiere f : Filiere.values()) {
            int i = f.ordinal();
            Duration moyenne = prisEnCharge[i] == 0 ? Duration.ZERO
                    : Duration.ofSeconds(attenteTotaleSecondes[i] / prisEnCharge[i]);
            double taux = prisEnCharge[i] == 0 ? 0 : (double) dansLesDelais[i] / prisEnCharge[i];
            resultat.add(new StatistiqueFiliere(f, orientes[i], enAttente[i], prisEnCharge[i], moyenne, taux));
        }
        return resultat;
    }

    /** Nombre d'arrivées pour chaque heure de la journée (indice 0 = de 0 h à 1 h). */
    public int[] affluenceParHeure(LocalDate jour) throws SQLException {
        int[] parHeure = new int[24];
        for (Passage p : passagesDuJour(jour)) {
            parHeure[p.getDateArrivee().getHour()]++;
        }
        return parHeure;
    }

    /** Répartition des passages terminés du jour par classe CCMU. */
    public Map<Ccmu, Integer> repartitionCcmu(LocalDate jour) throws SQLException {
        Map<Ccmu, Integer> repartition = new EnumMap<>(Ccmu.class);
        for (Passage p : passagesDuJour(jour)) {
            if (p.getCcmu() != null) {
                repartition.merge(p.getCcmu(), 1, Integer::sum);
            }
        }
        return repartition;
    }
}
