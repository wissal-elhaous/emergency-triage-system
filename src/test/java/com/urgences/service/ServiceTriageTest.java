package com.urgences.service;

import com.urgences.dao.EvaluationTriDao;
import com.urgences.dao.JournalDao;
import com.urgences.dao.PassageDao;
import com.urgences.evenement.TypeEvenement;
import com.urgences.modele.NiveauTri;
import com.urgences.modele.Passage;
import com.urgences.modele.StatutPassage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

class ServiceTriageTest {

    @TempDir
    Path dossier;

    private ContexteService ctx;

    @BeforeEach
    void preparer() throws SQLException {
        ctx = new ContexteService(dossier);
    }

    private List<String> nomsDansLaFile() {
        List<String> noms = new ArrayList<>();
        for (Passage p : ctx.triage.fileTriee()) {
            noms.add(p.getPatient().getNom());
        }
        return noms;
    }

    @Test
    void uneArriveeEstEnregistreeMaisPasEncoreDansLaFile() throws SQLException {
        Passage p = ctx.arrivee("DUPONT");
        assertTrue(p.getId() > 0);
        assertEquals(StatutPassage.ATTENTE_TRI, p.getStatut());
        assertEquals(0, ctx.triage.tailleFile());
        assertEquals(1, ctx.triage.patientsATrier().size());
        assertEquals(TypeEvenement.ARRIVEE, ctx.evenements.get(0).type());
    }

    @Test
    void leTriPlaceLePatientDansLaFileEtLaBase() throws SQLException {
        Passage p = ctx.arrivee("DUPONT");
        ctx.triage.trier(p.getId(), NiveauTri.JAUNE, ctx.ioa);

        assertEquals(1, ctx.triage.tailleFile());
        Passage enBase = ctx.bdd.lire(c -> new PassageDao().trouverParId(c, p.getId())).orElseThrow();
        assertEquals(StatutPassage.EN_ATTENTE, enBase.getStatut());
        assertEquals(1, ctx.bdd.lire(c -> new EvaluationTriDao().historique(c, p.getId())).size());
        assertEquals(TypeEvenement.TRIAGE, ctx.evenements.get(1).type());
    }

    @Test
    void laFileSuitLOrdreDUrgence() throws SQLException {
        Passage vert = ctx.arrivee("VERT");
        ctx.horloge.avancer(5);
        Passage rouge = ctx.arrivee("ROUGE");
        ctx.horloge.avancer(5);
        Passage orange = ctx.arrivee("ORANGE");
        ctx.triage.trier(vert.getId(), NiveauTri.VERT, ctx.ioa);
        ctx.triage.trier(rouge.getId(), NiveauTri.ROUGE, ctx.ioa);
        ctx.triage.trier(orange.getId(), NiveauTri.ORANGE, ctx.ioa);

        assertEquals(List.of("ROUGE", "ORANGE", "VERT"), nomsDansLaFile());
    }

    @Test
    void unRetriFaitRemonterLePatientEtGardeLHistorique() throws SQLException {
        Passage a = ctx.arrivee("A");
        Passage b = ctx.arrivee("B");
        ctx.triage.trier(a.getId(), NiveauTri.VERT, ctx.ioa);
        ctx.triage.trier(b.getId(), NiveauTri.JAUNE, ctx.ioa);
        assertEquals(List.of("B", "A"), nomsDansLaFile());

        ctx.horloge.avancer(40);
        ctx.triage.retrier(a.getId(), NiveauTri.ORANGE, ctx.ioa, "douleur thoracique");

        assertEquals(List.of("A", "B"), nomsDansLaFile());
        assertEquals(2, ctx.bdd.lire(c -> new EvaluationTriDao().historique(c, a.getId())).size());
    }

    @Test
    void onNePeutPasRetrierUnPatientNonTrie() throws SQLException {
        Passage p = ctx.arrivee("DUPONT");
        ErreurMetier e = assertThrows(ErreurMetier.class,
                () -> ctx.triage.retrier(p.getId(), NiveauTri.ROUGE, ctx.ioa, null));
        assertEquals(ErreurMetier.Code.ETAT_INVALIDE, e.getCode());
    }

    @Test
    void unPassageInconnuEstSignale() {
        ErreurMetier e = assertThrows(ErreurMetier.class,
                () -> ctx.triage.trier(999, NiveauTri.ROUGE, ctx.ioa));
        assertEquals(ErreurMetier.Code.INTROUVABLE, e.getCode());
    }

    @Test
    void unTriRefuseNeLaisseAucuneTrace() throws SQLException {
        Passage p = ctx.arrivee("DUPONT");
        ctx.triage.trier(p.getId(), NiveauTri.JAUNE, ctx.ioa);
        int journalAvant = ctx.bdd.lire(c -> new JournalDao().trouverTous(c)).size();

        assertThrows(ErreurMetier.class, () -> ctx.triage.trier(p.getId(), NiveauTri.ROUGE, ctx.ioa));

        assertEquals(NiveauTri.JAUNE, ctx.triage.fileTriee().get(0).getNiveauTri());
        assertEquals(journalAvant, ctx.bdd.lire(c -> new JournalDao().trouverTous(c)).size());
    }

    @Test
    void lesPatientsEnRetardSontDetectes() throws SQLException {
        Passage p = ctx.arrivee("DUPONT");
        ctx.triage.trier(p.getId(), NiveauTri.ORANGE, ctx.ioa);   // délai : 10 min
        assertTrue(ctx.triage.patientsEnRetard().isEmpty());
        ctx.horloge.avancer(11);
        assertEquals(1, ctx.triage.patientsEnRetard().size());
    }

    @Test
    void laFileEstRestaureeApresUnRedemarrage() throws SQLException {
        Passage a = ctx.arrivee("A");
        Passage b = ctx.arrivee("B");
        ctx.triage.trier(a.getId(), NiveauTri.BLEU, ctx.ioa);
        ctx.triage.trier(b.getId(), NiveauTri.ORANGE, ctx.ioa);

        // Nouveau service sur la même base, comme après un redémarrage du serveur
        ServiceTriage apresRedemarrage = new ServiceTriage(ctx.bdd, ctx.diffuseur, ctx.horloge);
        assertEquals(0, apresRedemarrage.tailleFile());
        apresRedemarrage.recharger();
        assertEquals(2, apresRedemarrage.tailleFile());
        assertEquals("B", apresRedemarrage.fileTriee().get(0).getPatient().getNom());
    }

    /** 4 infirmiers trient 40 patients en même temps : aucun patient perdu ni doublé. */
    @Test
    void desTrisSimultanesGardentUneFileCoherente() throws Exception {
        List<Passage> arrivees = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            arrivees.add(ctx.arrivee("P" + i));
        }
        NiveauTri[] niveaux = NiveauTri.values();
        ExecutorService pool = Executors.newFixedThreadPool(4);
        CountDownLatch depart = new CountDownLatch(1);
        List<Future<?>> taches = new ArrayList<>();
        for (int i = 0; i < arrivees.size(); i++) {
            long id = arrivees.get(i).getId();
            NiveauTri niveau = niveaux[i % niveaux.length];
            taches.add(pool.submit(() -> {
                depart.await();
                ctx.triage.trier(id, niveau, ctx.ioa);
                ctx.triage.fileTriee();              // des lectures se mêlent aux écritures
                return null;
            }));
        }
        depart.countDown();
        for (Future<?> t : taches) {
            t.get();
        }
        pool.shutdown();

        assertEquals(40, ctx.triage.tailleFile());
        assertEquals(40, ctx.bdd.lire(c -> new PassageDao().trouverParStatut(c, StatutPassage.EN_ATTENTE)).size());
        List<Passage> file = ctx.triage.fileTriee();
        for (int i = 0; i < 8; i++) {
            assertEquals(NiveauTri.ROUGE, file.get(i).getNiveauTri());
        }
    }
}
