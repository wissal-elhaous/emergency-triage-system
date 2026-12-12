package com.urgences.simulation;

import com.urgences.modele.Ccmu;
import com.urgences.modele.NiveauTri;
import com.urgences.modele.Orientation;

import java.util.Random;

/**
 * Tirages aléatoires de la simulation. Le générateur est fourni de l'extérieur :
 * avec une graine fixe, une simulation se rejoue à l'identique.
 */
public class Tirage {

    /** Répartition indicative des niveaux de tri aux urgences (somme = 1). */
    static final double[] PROPORTIONS = {0.01, 0.10, 0.30, 0.45, 0.14};

    /** Durée moyenne d'une prise en charge médicale, en minutes, par niveau. */
    static final double[] CONSULTATION_MOYENNE_MIN = {60, 45, 30, 20, 15};

    private static final String[][] MOTIFS = {
            {"Arrêt cardio-respiratoire", "Détresse respiratoire sévère", "Polytraumatisme"},
            {"Douleur thoracique", "Dyspnée, saturation 89 %", "Déficit neurologique brutal"},
            {"Douleur abdominale intense", "Fièvre chez un patient fragile", "Traumatisme crânien sans perte de connaissance"},
            {"Entorse de cheville", "Plaie à suturer", "Fièvre 39 °C depuis 2 jours"},
            {"Renouvellement d'ordonnance", "Petite plaie superficielle", "Douleur dentaire"}
    };

    private static final String[] NOMS = {"ALAOUI", "BENNANI", "DUPONT", "MARTIN", "HADDAD", "TAZI", "ROUX",
            "EL IDRISSI", "CHRAIBI", "LEFEVRE", "AMRANI", "BERRADA", "MOREAU", "FASSI", "NAJI"};
    private static final String[] PRENOMS = {"Marie", "Youssef", "Fatima", "Paul", "Nadia", "Omar", "Claire",
            "Karim", "Salma", "Lucas", "Ines", "Mehdi", "Sara", "Hamza", "Lina"};

    private final Random hasard;

    public Tirage(Random hasard) {
        this.hasard = hasard;
    }

    /**
     * Loi exponentielle de moyenne donnée (méthode de l'inverse : -m × ln(1 - U)).
     * Des délais exponentiels entre arrivées donnent un processus de Poisson :
     * c'est le modèle classique des arrivées indépendantes dans une file d'attente.
     */
    public double exponentielle(double moyenne) {
        return -moyenne * Math.log(1 - hasard.nextDouble());
    }

    public NiveauTri niveau() {
        double u = hasard.nextDouble();
        double cumul = 0;
        for (int i = 0; i < PROPORTIONS.length; i++) {
            cumul += PROPORTIONS[i];
            if (u < cumul) {
                return NiveauTri.values()[i];
            }
        }
        return NiveauTri.BLEU;
    }

    public String motif(NiveauTri n) {
        String[] choix = MOTIFS[n.ordinal()];
        return choix[hasard.nextInt(choix.length)];
    }

    public String nom()    { return NOMS[hasard.nextInt(NOMS.length)]; }
    public String prenom() { return PRENOMS[hasard.nextInt(PRENOMS.length)]; }
    public String sexe()   { return hasard.nextBoolean() ? "F" : "M"; }

    /** Durée de consultation simulée, en minutes. */
    public double dureeConsultation(NiveauTri n) {
        return exponentielle(CONSULTATION_MOYENNE_MIN[n.ordinal()]);
    }

    /** CCMU plausible pour un niveau de tri. */
    public Ccmu ccmu(NiveauTri n) {
        return switch (n) {
            case ROUGE  -> hasard.nextBoolean() ? Ccmu.QUATRE : Ccmu.CINQ;
            case ORANGE -> Ccmu.TROIS;
            case JAUNE  -> hasard.nextBoolean() ? Ccmu.DEUX : Ccmu.TROIS;
            case VERT   -> hasard.nextBoolean() ? Ccmu.UN : Ccmu.DEUX;
            case BLEU   -> Ccmu.UN;
        };
    }

    public Orientation orientation(NiveauTri n) {
        double probaHospitalisation = switch (n) {
            case ROUGE -> 0.9;
            case ORANGE -> 0.5;
            case JAUNE -> 0.2;
            case VERT -> 0.05;
            case BLEU -> 0.0;
        };
        return hasard.nextDouble() < probaHospitalisation ? Orientation.HOSPITALISATION : Orientation.DOMICILE;
    }
}
