package com.urgences.modele;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DossierModeleTest {

    @Test
    void lesConstantesPlausiblesSontAcceptees() {
        Constantes c = new Constantes(130, 80, 88, 16, 97, 37.2, 3, 15, 1.1);
        assertFalse(c.estVide());
        assertTrue(Constantes.AUCUNE.estVide());
    }

    @Test
    void uneFauteDeFrappeEstRefusee() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> new Constantes(1200, null, null, null, null, null, null, null, null));
        assertTrue(e.getMessage().contains("Tension systolique"));
        assertThrows(IllegalArgumentException.class,
                () -> new Constantes(null, null, null, null, 101, null, null, null, null));
        assertThrows(IllegalArgumentException.class,
                () -> new Constantes(null, null, null, null, null, null, 11, null, null));
        assertThrows(IllegalArgumentException.class,
                () -> new Constantes(80, 90, null, null, null, null, null, null, null), "diastolique > systolique");
    }

    @Test
    void laCinEstNormaliseeEtVerifiee() {
        Patient p = new Patient(0, "Alaoui", "Youssef", null, "M", null);
        p.renseignerAdministratif(" bk 123456 ", "0612345678", null, null, null, Couverture.AMO_CNSS, "123");
        assertEquals("BK123456", p.getCin());
        assertThrows(IllegalArgumentException.class,
                () -> p.renseignerAdministratif("123ABC", null, null, null, null, null, null));
    }

    @Test
    void leGroupeSanguinEstVerifie() {
        Patient p = new Patient(0, "Alaoui", "Youssef", null, "M", null);
        p.renseignerMedical("ab+", "Pénicilline", "HTA", "Amlodipine 5 mg");
        assertEquals("AB+", p.getGroupeSanguin());
        assertThrows(IllegalArgumentException.class, () -> p.renseignerMedical("C+", null, null, null));
        p.renseignerMedical("  ", " ", null, "");
        assertNull(p.getGroupeSanguin());
        assertNull(p.getAllergies());
    }

    @Test
    void uneNaissanceDansLeFuturEstRefusee() {
        assertThrows(IllegalArgumentException.class, () -> new Patient(0, "A", "B",
                java.time.LocalDate.now().plusDays(1), null, null));
    }

    @Test
    void unAgentDAccueilPeutEnregistrerMaisNEstPasSoignant() {
        Utilisateur agent = Utilisateur.creer(Role.AGENT_ACCUEIL, 1, "accueil", "h", "s", "A", "B", true);
        assertTrue(agent instanceof PeutEnregistrerArrivee);
        assertFalse(agent instanceof Soignant);
        assertTrue(new Infirmier(2, "i", "h", "s", "A", "B", true) instanceof Soignant);
        assertFalse(new Medecin(3, "m", "h", "s", "A", "B", true) instanceof PeutEnregistrerArrivee);
    }
}
