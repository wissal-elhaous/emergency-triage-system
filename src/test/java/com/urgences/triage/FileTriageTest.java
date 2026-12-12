package com.urgences.triage;

import com.urgences.modele.NiveauTri;
import com.urgences.modele.Passage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Random;

import static com.urgences.Fabrique.ioa;
import static com.urgences.Fabrique.passage;
import static org.junit.jupiter.api.Assertions.*;

class FileTriageTest {

    private FileTriage file;

    @BeforeEach
    void preparer() {
        file = new FileTriage();
    }

    @Test
    void uneFileVideNeRenvoieRien() {
        assertTrue(file.estVide());
        assertNull(file.consulter());
        assertNull(file.extraire());
    }

    @Test
    void lesPatientsSortentParOrdreDUrgence() {
        file.ajouter(passage(1, 0, NiveauTri.VERT));     // échéance T0 + 120
        file.ajouter(passage(2, 5, NiveauTri.JAUNE));    // échéance T0 + 65
        file.ajouter(passage(3, 10, NiveauTri.ROUGE));   // immédiat
        file.ajouter(passage(4, 15, NiveauTri.ORANGE));  // échéance T0 + 25
        file.ajouter(passage(5, 20, NiveauTri.BLEU));    // échéance T0 + 260

        assertEquals(3, file.consulter().getId());
        assertEquals(List.of(3L, 4L, 2L, 1L, 5L), idsExtraits());
    }

    @Test
    void lInstantaneEstTrieSansViderLaFile() {
        file.ajouter(passage(1, 0, NiveauTri.BLEU));
        file.ajouter(passage(2, 0, NiveauTri.ORANGE));
        List<Long> ids = new ArrayList<>();
        for (Passage p : file.instantane()) {
            ids.add(p.getId());
        }
        assertEquals(List.of(2L, 1L), ids);
        assertEquals(2, file.taille());
    }

    @Test
    void unPatientQuiSAggraveRemonteEnTete() {
        Passage p = passage(1, 0, NiveauTri.BLEU);
        file.ajouter(p);
        file.ajouter(passage(2, 0, NiveauTri.JAUNE));
        file.ajouter(passage(3, 0, NiveauTri.VERT));
        assertEquals(2, file.consulter().getId());

        p.trier(NiveauTri.ORANGE, ioa());
        file.mettreAJour(p);

        assertEquals(1, file.consulter().getId());
        assertTrue(file.estCoherent());
    }

    @Test
    void onPeutRetirerUnPatientAuMilieuDeLaFile() {
        for (int i = 1; i <= 7; i++) {
            file.ajouter(passage(i, i, NiveauTri.JAUNE));
        }
        assertEquals(4, file.retirer(4).getId());
        assertFalse(file.contient(4));
        assertNull(file.retirer(4), "déjà retiré");
        assertTrue(file.estCoherent());
        assertEquals(List.of(1L, 2L, 3L, 5L, 6L, 7L), idsExtraits());
    }

    @Test
    void unPassageNonTrieEstRefuse() {
        assertThrows(IllegalArgumentException.class, () -> file.ajouter(passage(1, 0)));
    }

    @Test
    void unDoublonEstRefuse() {
        file.ajouter(passage(1, 0, NiveauTri.JAUNE));
        assertThrows(IllegalArgumentException.class,
                () -> file.ajouter(passage(1, 0, NiveauTri.VERT)));
    }

    @Test
    void mettreAJourUnPassageAbsentEchoue() {
        assertThrows(NoSuchElementException.class,
                () -> file.mettreAJour(passage(1, 0, NiveauTri.JAUNE)));
    }

    /**
     * Test aléatoire : 5 000 opérations mélangées (ajout, extraction, re-tri, retrait).
     * Après chacune, le tas doit rester cohérent et son sommet doit être le minimum
     * calculé « naïvement » sur une simple liste.
     */
    @Test
    void testAleatoireContreUneListeDeReference() {
        Random hasard = new Random(42);
        ComparateurUrgence cmp = new ComparateurUrgence();
        List<Passage> reference = new ArrayList<>();
        NiveauTri[] niveaux = NiveauTri.values();
        long prochainId = 1;

        for (int op = 0; op < 5_000; op++) {
            int choix = hasard.nextInt(10);
            if (choix < 5 || reference.isEmpty()) {                     // ajout
                Passage p = passage(prochainId++, hasard.nextInt(600),
                        niveaux[hasard.nextInt(niveaux.length)]);
                file.ajouter(p);
                reference.add(p);
            } else if (choix < 7) {                                     // extraction
                Passage attendu = reference.stream().min(cmp).orElseThrow();
                assertSame(attendu, file.extraire());
                reference.remove(attendu);
            } else if (choix < 9) {                                     // re-tri
                Passage p = reference.get(hasard.nextInt(reference.size()));
                p.trier(niveaux[hasard.nextInt(niveaux.length)], ioa());
                file.mettreAJour(p);
            } else {                                                    // retrait
                Passage p = reference.remove(hasard.nextInt(reference.size()));
                assertSame(p, file.retirer(p.getId()));
            }

            assertTrue(file.estCoherent(), "tas incohérent à l'opération " + op);
            assertEquals(reference.size(), file.taille());
            if (!reference.isEmpty()) {
                assertSame(reference.stream().min(cmp).orElseThrow(), file.consulter());
            }
        }
    }

    private List<Long> idsExtraits() {
        List<Long> ids = new ArrayList<>();
        while (!file.estVide()) {
            ids.add(file.extraire().getId());
        }
        return ids;
    }
}
