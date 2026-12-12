package com.urgences.triage;

import com.urgences.modele.Filiere;
import com.urgences.modele.NiveauTri;
import com.urgences.modele.Passage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static com.urgences.Fabrique.passage;
import static org.junit.jupiter.api.Assertions.*;

class ChoixParFiliereTest {

    private FileTriage file;

    @BeforeEach
    void preparer() {
        file = new FileTriage();
    }

    private Passage dans(long id, int minutes, NiveauTri niveau, Filiere filiere) {
        Passage p = passage(id, minutes, niveau);
        p.orienter(filiere);
        file.ajouter(p);
        return p;
    }

    @Test
    void uneFileVideNeDonneRien() {
        assertNull(ChoixParFiliere.choisir(file, EnumSet.of(Filiere.MEDECINE)));
    }

    @Test
    void unMedecinPolyvalentRecoitLePlusUrgentDeToutLeService() {
        dans(1, 0, NiveauTri.JAUNE, Filiere.MEDECINE);
        dans(2, 5, NiveauTri.ORANGE, Filiere.TRAUMATOLOGIE);
        ChoixParFiliere.Choix choix = ChoixParFiliere.choisir(file, Set.of());
        assertEquals(2, choix.passage().getId());
        assertFalse(choix.renfort());
    }

    @Test
    void unMedecinRecoitLePlusUrgentDeSaFiliereMemeSiUnAutreEstPlusUrgentAilleurs() {
        dans(1, 0, NiveauTri.ORANGE, Filiere.TRAUMATOLOGIE);   // plus urgent, mais en traumatologie
        dans(2, 5, NiveauTri.VERT, Filiere.MEDECINE);
        dans(3, 10, NiveauTri.JAUNE, Filiere.MEDECINE);         // le plus urgent de médecine
        ChoixParFiliere.Choix choix = ChoixParFiliere.choisir(file, EnumSet.of(Filiere.MEDECINE));
        assertEquals(3, choix.passage().getId());
        assertFalse(choix.renfort());
        assertEquals(1, ChoixParFiliere.choisir(file, EnumSet.of(Filiere.TRAUMATOLOGIE)).passage().getId());
    }

    @Test
    void unPatientRougePasseAvantToutQuelleQueSoitSaFiliere() {
        dans(1, 0, NiveauTri.JAUNE, Filiere.MEDECINE);
        dans(2, 30, NiveauTri.ROUGE, Filiere.TRAUMATOLOGIE);
        ChoixParFiliere.Choix choix = ChoixParFiliere.choisir(file, EnumSet.of(Filiere.MEDECINE));
        assertEquals(2, choix.passage().getId(), "l'urgence vitale n'attend pas le traumatologue");
        assertFalse(choix.renfort());
    }

    @Test
    void sansPatientDansSesFilieresLeMedecinVientEnRenfort() {
        dans(1, 0, NiveauTri.VERT, Filiere.TRAUMATOLOGIE);
        dans(2, 5, NiveauTri.BLEU, Filiere.CIRCUIT_COURT);
        ChoixParFiliere.Choix choix = ChoixParFiliere.choisir(file, EnumSet.of(Filiere.PEDIATRIE));
        assertEquals(1, choix.passage().getId());
        assertTrue(choix.renfort());
    }

    @Test
    void unPatientTrieSansFiliereVaEnMedecine() {
        Passage p = passage(1, 0, NiveauTri.JAUNE);
        assertEquals(Filiere.MEDECINE, p.getFiliere());
    }
}
