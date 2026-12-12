package com.urgences.triage;

import com.urgences.modele.Constantes;
import com.urgences.modele.NiveauTri;

import java.util.ArrayList;
import java.util.List;

/**
 * Aide à la décision de l'infirmier d'accueil : à partir des constantes, signale les
 * critères de gravité et propose un niveau MINIMAL.
 *
 * <p><b>Ce n'est pas l'algorithme de Manchester</b>, qui repose sur le motif de recours et des
 * discriminants cliniques. Ces seuils simples servent de filet de sécurité : ils rappellent
 * qu'une constante grave impose un niveau élevé. L'infirmier garde toujours la décision.</p>
 */
public final class AideAuTri {

    /** Niveau proposé (null si aucune constante n'est préoccupante) et ce qui le justifie. */
    public record Suggestion(NiveauTri niveau, List<String> raisons) {
        public Suggestion {
            raisons = List.copyOf(raisons);
        }
    }

    private AideAuTri() { }

    public static Suggestion suggerer(Constantes c) {
        List<String> rouges = new ArrayList<>();
        List<String> oranges = new ArrayList<>();
        List<String> jaunes = new ArrayList<>();

        if (c.saturation() != null) {
            int s = c.saturation();
            if (s < 85) rouges.add("Saturation " + s + " % (< 85 %)");
            else if (s < 92) oranges.add("Saturation " + s + " % (< 92 %)");
            else if (s < 95) jaunes.add("Saturation " + s + " % (< 95 %)");
        }
        if (c.glasgow() != null) {
            int g = c.glasgow();
            if (g <= 8) rouges.add("Glasgow " + g + " (≤ 8)");
            else if (g <= 13) oranges.add("Glasgow " + g + " (≤ 13)");
            else if (g == 14) jaunes.add("Glasgow 14");
        }
        if (c.taSystolique() != null) {
            int t = c.taSystolique();
            if (t < 70) rouges.add("Tension systolique " + t + " mmHg (< 70)");
            else if (t < 90) oranges.add("Tension systolique " + t + " mmHg (< 90)");
            else if (t >= 220) oranges.add("Tension systolique " + t + " mmHg (≥ 220)");
            else if (t >= 180) jaunes.add("Tension systolique " + t + " mmHg (≥ 180)");
        }
        if (c.frequenceCardiaque() != null) {
            int f = c.frequenceCardiaque();
            if (f < 40 || f > 150) rouges.add("Fréquence cardiaque " + f + " /min");
            else if (f > 120) oranges.add("Fréquence cardiaque " + f + " /min (> 120)");
            else if (f > 100 || f < 50) jaunes.add("Fréquence cardiaque " + f + " /min");
        }
        if (c.frequenceRespiratoire() != null) {
            int f = c.frequenceRespiratoire();
            if (f < 8 || f > 35) rouges.add("Fréquence respiratoire " + f + " /min");
            else if (f > 25) oranges.add("Fréquence respiratoire " + f + " /min (> 25)");
            else if (f > 20) jaunes.add("Fréquence respiratoire " + f + " /min (> 20)");
        }
        if (c.temperature() != null) {
            double t = c.temperature();
            if (t >= 40 || t < 35) oranges.add("Température " + t + " °C");
            else if (t >= 38.5) jaunes.add("Température " + t + " °C (≥ 38,5)");
        }
        if (c.douleur() != null) {
            int d = c.douleur();
            if (d >= 8) oranges.add("Douleur " + d + "/10 (≥ 8)");
            else if (d >= 5) jaunes.add("Douleur " + d + "/10 (≥ 5)");
        }
        if (c.glycemie() != null) {
            double g = c.glycemie();
            if (g < 0.6) oranges.add("Glycémie " + g + " g/L (hypoglycémie)");
            else if (g > 3) oranges.add("Glycémie " + g + " g/L (> 3)");
        }

        List<String> raisons = new ArrayList<>(rouges);
        raisons.addAll(oranges);
        raisons.addAll(jaunes);
        NiveauTri niveau = !rouges.isEmpty() ? NiveauTri.ROUGE
                : !oranges.isEmpty() ? NiveauTri.ORANGE
                : !jaunes.isEmpty() ? NiveauTri.JAUNE
                : null;
        return new Suggestion(niveau, raisons);
    }
}
