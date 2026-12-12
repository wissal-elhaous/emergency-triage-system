package com.urgences.dao;

import com.urgences.modele.EntreeJournal;
import com.urgences.modele.EvaluationTri;
import com.urgences.modele.Infirmier;
import com.urgences.modele.NiveauTri;
import com.urgences.modele.Passage;
import com.urgences.modele.Patient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;

import static com.urgences.Fabrique.T0;
import static com.urgences.Fabrique.nouvelleBase;
import static org.junit.jupiter.api.Assertions.*;

class JournalEvaluationDaoTest {

    @TempDir
    Path dossier;

    private BaseDeDonnees bdd;
    private final JournalDao journal = new JournalDao();
    private final EvaluationTriDao evaluations = new EvaluationTriDao();

    @BeforeEach
    void preparer() throws SQLException {
        bdd = nouvelleBase(dossier);
    }

    @Test
    void lesEntreesLesPlusRecentesSortentEnPremier() throws SQLException {
        bdd.transaction(c -> {
            journal.ecrire(c, null, "DEMARRAGE", "serveur lancé");
            journal.ecrire(c, null, "ARRIVEE", "passage 1");
            journal.ecrire(c, null, "TRIAGE", "passage 1 : ORANGE");
            return null;
        });
        List<EntreeJournal> dernieres = bdd.lire(c -> journal.dernieres(c, 2));
        assertEquals(2, dernieres.size());
        assertEquals("TRIAGE", dernieres.get(0).action());
        assertEquals("ARRIVEE", dernieres.get(1).action());
    }

    @Test
    void uneActionAnnuleeNeLaissePasDeTraceDansLeJournal() throws SQLException {
        assertThrows(IllegalStateException.class, () -> bdd.transaction(c -> {
            journal.ecrire(c, null, "AFFECTER_BOX", "box 1");
            throw new IllegalStateException("échec de l'affectation");
        }));
        assertTrue(bdd.lire(c -> journal.trouverTous(c)).isEmpty());
    }

    @Test
    void leJournalNeSeModifiePas() {
        assertThrows(UnsupportedOperationException.class,
                () -> journal.mettreAJour(null, new EntreeJournal(1, T0, null, "X", "Y")));
    }

    @Test
    void lHistoriqueDuTriEstConserveDansLOrdre() throws SQLException {
        long passageId = bdd.transaction(c -> {
            Infirmier ioa = new Infirmier(0, "ioa", "h", "s", "MARTIN", "Sophie", true);
            new UtilisateurDao().inserer(c, ioa);
            Patient p = new Patient(0, "DUPONT", "Marie", null, null, null);
            new PatientDao().inserer(c, p);
            long id = new PassageDao().inserer(c, new Passage(0, p, "malaise", T0));
            evaluations.inserer(c, new EvaluationTri(0, id, ioa.getId(), NiveauTri.VERT, T0.plusMinutes(5), null));
            evaluations.inserer(c, new EvaluationTri(0, id, ioa.getId(), NiveauTri.ORANGE,
                    T0.plusMinutes(50), "douleur thoracique apparue en salle d'attente"));
            return id;
        });

        List<EvaluationTri> historique = bdd.lire(c -> evaluations.historique(c, passageId));
        assertEquals(2, historique.size());
        assertEquals(NiveauTri.VERT, historique.get(0).niveau());
        assertEquals(NiveauTri.ORANGE, historique.get(1).niveau());
        assertEquals(T0.plusMinutes(50), historique.get(1).date());
    }
}
