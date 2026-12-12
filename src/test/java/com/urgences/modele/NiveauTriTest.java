package com.urgences.modele;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static com.urgences.Fabrique.T0;
import static org.junit.jupiter.api.Assertions.*;

class NiveauTriTest {

    @Test
    void lesDelaisCorrespondentALEchelleDeManchester() {
        assertEquals(Duration.ZERO, NiveauTri.ROUGE.getDelaiMax());
        assertEquals(Duration.ofMinutes(10), NiveauTri.ORANGE.getDelaiMax());
        assertEquals(Duration.ofMinutes(60), NiveauTri.JAUNE.getDelaiMax());
        assertEquals(Duration.ofMinutes(120), NiveauTri.VERT.getDelaiMax());
        assertEquals(Duration.ofMinutes(240), NiveauTri.BLEU.getDelaiMax());
    }

    @Test
    void lEcheanceEstLArriveePlusLeDelai() {
        assertEquals(T0, NiveauTri.ROUGE.echeance(T0));
        assertEquals(T0.plusMinutes(60), NiveauTri.JAUNE.echeance(T0));
    }

    @Test
    void depuisNiveauRetrouveChaqueNiveau() {
        for (NiveauTri n : NiveauTri.values()) {
            assertEquals(n, NiveauTri.depuisNiveau(n.getNiveau()));
        }
    }

    @Test
    void unNiveauHorsEchelleEstRefuse() {
        assertThrows(IllegalArgumentException.class, () -> NiveauTri.depuisNiveau(0));
        assertThrows(IllegalArgumentException.class, () -> NiveauTri.depuisNiveau(6));
    }

    @Test
    void seulLeRougeEstImmediat() {
        assertTrue(NiveauTri.ROUGE.estImmediat());
        assertFalse(NiveauTri.ORANGE.estImmediat());
    }
}
