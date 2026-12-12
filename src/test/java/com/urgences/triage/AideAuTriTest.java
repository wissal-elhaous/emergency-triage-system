package com.urgences.triage;

import com.urgences.modele.Constantes;
import com.urgences.modele.NiveauTri;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AideAuTriTest {

    private static Constantes c(Integer tas, Integer fc, Integer spo2, Double temp, Integer douleur, Integer gcs) {
        return new Constantes(tas, null, fc, null, spo2, temp, douleur, gcs, null);
    }

    @Test
    void desConstantesNormalesNeSuggerentRien() {
        AideAuTri.Suggestion s = AideAuTri.suggerer(c(125, 80, 98, 37.0, 2, 15));
        assertNull(s.niveau());
        assertTrue(s.raisons().isEmpty());
        assertNull(AideAuTri.suggerer(Constantes.AUCUNE).niveau());
    }

    @Test
    void uneDetresseVitaleSuggereLeRouge() {
        assertEquals(NiveauTri.ROUGE, AideAuTri.suggerer(c(null, null, 82, null, null, null)).niveau());
        assertEquals(NiveauTri.ROUGE, AideAuTri.suggerer(c(null, null, null, null, null, 7)).niveau());
        assertEquals(NiveauTri.ROUGE, AideAuTri.suggerer(c(65, null, null, null, null, null)).niveau());
    }

    @Test
    void leCritereLePlusGraveLEmporteEtToutesLesRaisonsSontDonnees() {
        AideAuTri.Suggestion s = AideAuTri.suggerer(c(85, 130, 90, 38.6, 9, 15));
        assertEquals(NiveauTri.ORANGE, s.niveau());
        assertEquals(5, s.raisons().size());
        assertTrue(s.raisons().get(0).startsWith("Saturation"), "raisons triées par gravité");
    }

    @Test
    void uneFievreOuUneDouleurModereeSuggerentLeJaune() {
        assertEquals(NiveauTri.JAUNE, AideAuTri.suggerer(c(null, null, null, 38.7, null, null)).niveau());
        assertEquals(NiveauTri.JAUNE, AideAuTri.suggerer(c(null, null, null, null, 6, null)).niveau());
    }

    @Test
    void lHypoglycemieEstSignalee() {
        Constantes c = new Constantes(null, null, null, null, null, null, null, null, 0.45);
        assertEquals(NiveauTri.ORANGE, AideAuTri.suggerer(c).niveau());
    }
}
