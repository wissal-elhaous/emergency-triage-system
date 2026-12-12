package com.urgences.modele;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static com.urgences.Fabrique.*;
import static org.junit.jupiter.api.Assertions.*;

class PassageTest {

    @Test
    void unNouveauPassageAttendLeTri() {
        Passage p = passage(1, 0);
        assertEquals(StatutPassage.ATTENTE_TRI, p.getStatut());
        assertNull(p.getNiveauTri());
    }

    @Test
    void leMotifEstObligatoire() {
        assertThrows(IllegalArgumentException.class,
                () -> new Passage(1, patient("A"), "  ", T0));
    }

    @Test
    void leTriFixeNiveauEcheanceEtInfirmier() {
        Passage p = passage(1, 0);
        p.trier(NiveauTri.ORANGE, ioa());
        assertEquals(StatutPassage.EN_ATTENTE, p.getStatut());
        assertEquals(NiveauTri.ORANGE, p.getNiveauTri());
        assertEquals(T0.plusMinutes(10), p.getEcheance());
        assertEquals(Long.valueOf(10), p.getInfirmierId());
    }

    @Test
    void leRetriCalculeLEcheanceDepuisLArrivee() {
        Passage p = passage(1, 0, NiveauTri.VERT);   // échéance T0 + 120
        p.trier(NiveauTri.ORANGE, ioa());            // aggravation, une heure plus tard
        assertEquals(T0.plusMinutes(10), p.getEcheance());
    }

    @Test
    void cycleDeVieComplet() {
        Passage p = passage(1, 0, NiveauTri.JAUNE);
        p.prendreEnCharge(medecin(), T0.plusMinutes(45));
        assertEquals(StatutPassage.EN_SOINS, p.getStatut());
        assertEquals(Long.valueOf(20), p.getMedecinId());
        assertEquals(Duration.ofMinutes(45), p.dureeAttente(T0.plusHours(5)));

        p.cloturer(Ccmu.DEUX, Orientation.DOMICILE, T0.plusMinutes(90));
        assertEquals(StatutPassage.TERMINE, p.getStatut());
        assertEquals(Ccmu.DEUX, p.getCcmu());
        assertEquals(T0.plusMinutes(90), p.getDateSortie());
    }

    @Test
    void onNePeutPasPrendreEnChargeUnPatientNonTrie() {
        Passage p = passage(1, 0);
        assertThrows(IllegalStateException.class, () -> p.prendreEnCharge(medecin(), T0));
    }

    @Test
    void onNePeutPasTrierUnPatientDejaEnSoins() {
        Passage p = passage(1, 0, NiveauTri.JAUNE);
        p.prendreEnCharge(medecin(), T0);
        assertThrows(IllegalStateException.class, () -> p.trier(NiveauTri.ROUGE, ioa()));
    }

    @Test
    void onNePeutPasCloturerUnPatientQuiAttend() {
        Passage p = passage(1, 0, NiveauTri.JAUNE);
        assertThrows(IllegalStateException.class,
                () -> p.cloturer(Ccmu.UN, Orientation.DOMICILE, T0));
    }

    @Test
    void leRetardEstDetecteApresLEcheance() {
        Passage p = passage(1, 0, NiveauTri.ORANGE);   // échéance T0 + 10
        assertFalse(p.estEnRetard(T0.plusMinutes(10)));
        assertTrue(p.estEnRetard(T0.plusMinutes(11)));
        p.prendreEnCharge(medecin(), T0.plusMinutes(12));
        assertFalse(p.estEnRetard(T0.plusMinutes(30)), "en soins = plus en retard");
    }

    @Test
    void lesCodesCcmuSontRelus() {
        for (Ccmu c : Ccmu.values()) {
            assertEquals(c, Ccmu.depuisCode(c.getCode()));
        }
        assertThrows(IllegalArgumentException.class, () -> Ccmu.depuisCode("9"));
    }
}
