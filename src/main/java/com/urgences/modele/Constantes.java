package com.urgences.modele;

/**
 * Constantes relevées par l'infirmier d'accueil. Chaque valeur est facultative (null),
 * mais une valeur saisie doit être physiologiquement plausible : une faute de frappe
 * (« 1200 » au lieu de « 120 ») est refusée plutôt qu'enregistrée.
 *
 * @param taSystolique         tension artérielle systolique, mmHg
 * @param taDiastolique        tension artérielle diastolique, mmHg
 * @param frequenceCardiaque   battements par minute
 * @param frequenceRespiratoire cycles par minute
 * @param saturation           SpO2, %
 * @param temperature          °C
 * @param douleur              échelle visuelle analogique, 0 à 10
 * @param glasgow              score de Glasgow, 3 à 15
 * @param glycemie             g/L
 */
public record Constantes(Integer taSystolique, Integer taDiastolique, Integer frequenceCardiaque,
                         Integer frequenceRespiratoire, Integer saturation, Double temperature,
                         Integer douleur, Integer glasgow, Double glycemie) {

    public static final Constantes AUCUNE = new Constantes(null, null, null, null, null, null, null, null, null);

    public Constantes {
        verifier("Tension systolique", taSystolique, 40, 300);
        verifier("Tension diastolique", taDiastolique, 20, 200);
        verifier("Fréquence cardiaque", frequenceCardiaque, 20, 250);
        verifier("Fréquence respiratoire", frequenceRespiratoire, 4, 80);
        verifier("Saturation", saturation, 50, 100);
        verifier("Température", temperature, 30, 45);
        verifier("Douleur", douleur, 0, 10);
        verifier("Glasgow", glasgow, 3, 15);
        verifier("Glycémie", glycemie, 0.2, 6);
        if (taSystolique != null && taDiastolique != null && taDiastolique >= taSystolique) {
            throw new IllegalArgumentException("La tension diastolique doit être inférieure à la systolique");
        }
    }

    private static void verifier(String nom, Number valeur, double min, double max) {
        if (valeur != null && (valeur.doubleValue() < min || valeur.doubleValue() > max)) {
            throw new IllegalArgumentException(nom + " invalide : " + valeur
                    + " (attendu entre " + texte(min) + " et " + texte(max) + ")");
        }
    }

    private static String texte(double x) {
        return x == Math.rint(x) ? String.valueOf((long) x) : String.valueOf(x).replace('.', ',');
    }

    public boolean estVide() {
        return equals(AUCUNE);
    }
}
