package com.urgences.triage;

import com.urgences.modele.Filiere;
import com.urgences.modele.NiveauTri;
import com.urgences.modele.Passage;

import java.util.Set;

/**
 * Choisit le patient qu'un médecin doit appeler, selon ses filières.
 *
 * <ol>
 *   <li>Un médecin sans filière est polyvalent : il reçoit le plus urgent de toute la file.</li>
 *   <li>Sinon, il reçoit le plus urgent parmi les patients de ses filières et les patients
 *       de niveau 1 (rouge), qui passent avant tout le monde quelle que soit leur filière.</li>
 *   <li>Si aucun patient ne correspond, il vient en renfort : il reçoit le plus urgent de la file,
 *       pour qu'aucun patient n'attende alors qu'un médecin est libre.</li>
 * </ol>
 */
public final class ChoixParFiliere {

    /** Le patient choisi, et s'il a été pris hors des filières du médecin. */
    public record Choix(Passage passage, boolean renfort) { }

    private ChoixParFiliere() { }

    /** @return le choix, ou {@code null} si la file est vide */
    public static Choix choisir(FileTriage file, Set<Filiere> filieres) {
        Passage premier = file.consulter();
        if (premier == null) {
            return null;
        }
        if (filieres == null || filieres.isEmpty()) {
            return new Choix(premier, false);
        }
        Passage miens = file.premierParmi(p ->
                p.getNiveauTri() == NiveauTri.ROUGE || filieres.contains(p.getFiliere()));
        return miens != null ? new Choix(miens, false) : new Choix(premier, true);
    }
}
