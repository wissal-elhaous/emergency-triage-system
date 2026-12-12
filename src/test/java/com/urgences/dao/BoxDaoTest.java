package com.urgences.dao;

import com.urgences.modele.Box;
import com.urgences.modele.Passage;
import com.urgences.modele.Patient;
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

import static com.urgences.Fabrique.T0;
import static com.urgences.Fabrique.nouvelleBase;
import static org.junit.jupiter.api.Assertions.*;

class BoxDaoTest {

    @TempDir
    Path dossier;

    private BaseDeDonnees bdd;
    private final BoxDao boxes = new BoxDao();

    @BeforeEach
    void preparer() throws SQLException {
        bdd = nouvelleBase(dossier);
    }

    /** Crée {@code n} passages et renvoie leurs identifiants. */
    private List<Long> creerPassages(int n) throws SQLException {
        return bdd.transaction(c -> {
            List<Long> ids = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                Patient p = new Patient(0, "P" + i, "Test", null, null, null);
                new PatientDao().inserer(c, p);
                ids.add(new PassageDao().inserer(c, new Passage(0, p, "motif", T0)));
            }
            return ids;
        });
    }

    @Test
    void unBoxSOccupePuisSeLibere() throws SQLException {
        long passage = creerPassages(1).get(0);

        assertTrue(bdd.transaction(c -> boxes.affecterSiLibre(c, 1, passage)));
        Box occupe = bdd.lire(c -> boxes.trouverParId(c, 1)).orElseThrow();
        assertFalse(occupe.isLibre());
        assertEquals(Long.valueOf(passage), occupe.getPassageId());
        assertEquals(1, bdd.lire(c -> boxes.trouverParPassage(c, passage)).orElseThrow().getId());

        bdd.transaction(c -> {
            boxes.liberer(c, 1);
            return null;
        });
        assertTrue(bdd.lire(c -> boxes.trouverParId(c, 1)).orElseThrow().isLibre());
    }

    @Test
    void unBoxDejaPrisNEstPasReattribue() throws SQLException {
        List<Long> ids = creerPassages(2);
        assertTrue(bdd.transaction(c -> boxes.affecterSiLibre(c, 1, ids.get(0))));
        assertFalse(bdd.transaction(c -> boxes.affecterSiLibre(c, 1, ids.get(1))));
        assertEquals(2, bdd.lire(c -> boxes.premierLibre(c)).orElseThrow().getId());
    }

    @Test
    void aucunBoxLibreQuandToutEstOccupe() throws SQLException {
        List<Long> ids = creerPassages(6);
        bdd.transaction(c -> {
            for (int i = 0; i < 6; i++) {
                boxes.affecterSiLibre(c, i + 1, ids.get(i));
            }
            return null;
        });
        assertTrue(bdd.lire(c -> boxes.premierLibre(c)).isEmpty());
    }

    /**
     * 8 threads, chacun avec sa propre connexion, tentent EN MÊME TEMPS d'occuper le box 1
     * pour 8 patients différents. Un seul doit réussir.
     */
    @Test
    void enConcurrenceUnSeulMedecinObtientLeBox() throws Exception {
        List<Long> ids = creerPassages(8);
        CountDownLatch depart = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Future<Boolean>> resultats = new ArrayList<>();
        for (long passageId : ids) {
            resultats.add(pool.submit(() -> {
                depart.await();                                  // tous partent ensemble
                return bdd.transaction(c -> boxes.affecterSiLibre(c, 1, passageId));
            }));
        }
        depart.countDown();

        int reussites = 0;
        for (Future<Boolean> r : resultats) {
            if (r.get()) {
                reussites++;
            }
        }
        pool.shutdown();

        assertEquals(1, reussites);
        Long occupant = bdd.lire(c -> boxes.trouverParId(c, 1)).orElseThrow().getPassageId();
        assertTrue(ids.contains(occupant));
    }
}
