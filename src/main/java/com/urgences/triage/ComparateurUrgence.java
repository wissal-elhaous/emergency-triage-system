package com.urgences.triage;

import com.urgences.modele.Passage;

import java.util.Comparator;

/**
 * Ordre de passage des patients triés. « Plus petit » = « plus urgent ».
 *
 * <ol>
 *   <li>Un patient rouge passe avant tous les autres niveaux.</li>
 *   <li>Sinon, l'échéance la plus proche passe en premier : un patient peu grave
 *       qui attend depuis longtemps finit par passer devant (pas de famine).</li>
 *   <li>À échéance égale, l'identifiant le plus petit (arrivé le premier) passe en premier,
 *       ce qui rend l'ordre stable et déterministe.</li>
 * </ol>
 */
public class ComparateurUrgence implements Comparator<Passage> {

    @Override
    public int compare(Passage a, Passage b) {
        if (a.getNiveauTri() == null || b.getNiveauTri() == null) {
            throw new IllegalArgumentException("Seuls des passages triés peuvent être comparés");
        }
        boolean aRouge = a.getNiveauTri().estImmediat();
        boolean bRouge = b.getNiveauTri().estImmediat();
        if (aRouge != bRouge) {
            return aRouge ? -1 : 1;
        }
        int parEcheance = a.getEcheance().compareTo(b.getEcheance());
        if (parEcheance != 0) {
            return parEcheance;
        }
        return Long.compare(a.getId(), b.getId());
    }
}
