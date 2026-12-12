package com.urgences.service;

import com.urgences.modele.Ccmu;
import com.urgences.modele.NiveauTri;
import com.urgences.modele.Orientation;
import com.urgences.modele.Passage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static com.urgences.Fabrique.T0;
import static org.junit.jupiter.api.Assertions.*;

class ServiceStatistiquesTest {

    @TempDir
    Path dossier;

    private ContexteService ctx;
    private ServiceStatistiques stats;

    @BeforeEach
    void preparer() throws SQLException {
        ctx = new ContexteService(dossier);
        stats = new ServiceStatistiques(ctx.bdd);
    }

    /** Patient jaune (délai 60 min) pris en charge après {@code attente} minutes, puis clôturé. */
    private void jaunePrisEnChargeApres(int attente) throws SQLException {
        Passage p = ctx.arrivee("J");
        ctx.triage.trier(p.getId(), NiveauTri.JAUNE, ctx.ioa);
        ctx.horloge.avancer(attente);
        Affectation a = ctx.affectation.appelerPatientSuivant(ctx.medecin);
        ctx.affectation.cloturerPassage(a.passage().getId(), Ccmu.DEUX, Orientation.DOMICILE, ctx.medecin);
    }

    @Test
    void attenteMoyenneEtRespectDesDelaisParNiveau() throws SQLException {
        jaunePrisEnChargeApres(30);      // dans les délais
        jaunePrisEnChargeApres(90);      // hors délai

        StatistiqueNiveau jaune = stats.parNiveau(T0.toLocalDate()).get(NiveauTri.JAUNE.ordinal());
        assertEquals(2, jaune.nombrePrisEnCharge());
        assertEquals(Duration.ofMinutes(60), jaune.attenteMoyenne());
        assertEquals(0.5, jaune.tauxRespectDelai(), 1e-9);
    }

    @Test
    void lesNiveauxSansPatientValentZero() throws SQLException {
        List<StatistiqueNiveau> parNiveau = stats.parNiveau(T0.toLocalDate());
        assertEquals(5, parNiveau.size());
        assertEquals(0, parNiveau.get(0).nombrePrisEnCharge());
        assertEquals(Duration.ZERO, parNiveau.get(0).attenteMoyenne());
    }

    @Test
    void lAffluenceEstCompteeParHeure() throws SQLException {
        ctx.arrivee("A");                 // 08 h 00
        ctx.horloge.avancer(30);
        ctx.arrivee("B");                 // 08 h 30
        ctx.horloge.avancer(60);
        ctx.arrivee("C");                 // 09 h 30
        int[] affluence = stats.affluenceParHeure(T0.toLocalDate());
        assertEquals(2, affluence[8]);
        assertEquals(1, affluence[9]);
        assertEquals(0, affluence[10]);
    }

    @Test
    void laRepartitionCcmuCompteLesPassagesTermines() throws SQLException {
        jaunePrisEnChargeApres(10);
        jaunePrisEnChargeApres(10);
        Map<Ccmu, Integer> repartition = stats.repartitionCcmu(T0.toLocalDate());
        assertEquals(Integer.valueOf(2), repartition.get(Ccmu.DEUX));
        assertNull(repartition.get(Ccmu.QUATRE));
    }
}
