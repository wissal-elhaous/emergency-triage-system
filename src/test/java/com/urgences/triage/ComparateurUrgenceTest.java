package com.urgences.triage;

import com.urgences.modele.NiveauTri;
import com.urgences.modele.Passage;
import org.junit.jupiter.api.Test;

import static com.urgences.Fabrique.passage;
import static org.junit.jupiter.api.Assertions.*;

class ComparateurUrgenceTest {

    private final ComparateurUrgence cmp = new ComparateurUrgence();

    @Test
    void unRougeArriveTardPasseAvantUnOrangeAncien() {
        Passage orange = passage(1, 0, NiveauTri.ORANGE);   // échéance T0 + 10
        Passage rouge = passage(2, 60, NiveauTri.ROUGE);    // échéance T0 + 60
        assertTrue(cmp.compare(rouge, orange) < 0);
        assertTrue(cmp.compare(orange, rouge) > 0);
    }

    @Test
    void entreNiveauxNonRougesLEcheanceDecide() {
        Passage bleuAncien = passage(1, 0, NiveauTri.BLEU);   // échéance T0 + 240
        Passage vertRecent = passage(2, 150, NiveauTri.VERT); // échéance T0 + 270
        assertTrue(cmp.compare(bleuAncien, vertRecent) < 0, "pas de famine pour le bleu");
    }

    @Test
    void aEcheanceEgaleLePremierArrivePasseDevant() {
        Passage a = passage(1, 0, NiveauTri.JAUNE);
        Passage b = passage(2, 0, NiveauTri.JAUNE);
        assertTrue(cmp.compare(a, b) < 0);
        assertEquals(0, cmp.compare(a, a));
    }

    @Test
    void unPassageNonTrieNePeutPasEtreCompare() {
        Passage trie = passage(1, 0, NiveauTri.JAUNE);
        Passage nonTrie = passage(2, 0);
        assertThrows(IllegalArgumentException.class, () -> cmp.compare(trie, nonTrie));
    }
}
