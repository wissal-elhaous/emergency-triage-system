package com.urgences.dao;

import com.urgences.modele.Ccmu;
import com.urgences.modele.Infirmier;
import com.urgences.modele.Medecin;
import com.urgences.modele.NiveauTri;
import com.urgences.modele.Orientation;
import com.urgences.modele.Passage;
import com.urgences.modele.Patient;
import com.urgences.modele.StatutPassage;
import com.urgences.triage.FileTriage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static com.urgences.Fabrique.T0;
import static com.urgences.Fabrique.nouvelleBase;
import static org.junit.jupiter.api.Assertions.*;

class PassageDaoTest {

    @TempDir
    Path dossier;

    private BaseDeDonnees bdd;
    private final PassageDao passages = new PassageDao();
    private final PatientDao patients = new PatientDao();
    private Infirmier ioa;
    private Medecin medecin;

    @BeforeEach
    void preparer() throws SQLException {
        bdd = nouvelleBase(dossier);
        UtilisateurDao utilisateurs = new UtilisateurDao();
        ioa = new Infirmier(0, "ioa", "h", "s", "MARTIN", "Sophie", true);
        medecin = new Medecin(0, "doc", "h", "s", "BENALI", "Karim", true);
        bdd.transaction(c -> {
            utilisateurs.inserer(c, ioa);
            utilisateurs.inserer(c, medecin);
            return null;
        });
    }

    /** Enregistre un patient et son passage, arrivé {@code minutes} après T0. */
    private Passage nouveauPassage(String nom, int minutes) throws SQLException {
        return bdd.transaction(c -> {
            Patient p = new Patient(0, nom, "Test", null, null, null);
            patients.inserer(c, p);
            Passage passage = new Passage(0, p, "douleur abdominale", T0.plusMinutes(minutes));
            passages.inserer(c, passage);
            return passage;
        });
    }

    private Passage relire(long id) throws SQLException {
        return bdd.lire(c -> passages.trouverParId(c, id)).orElseThrow();
    }

    @Test
    void unPassageCompletEstEnregistrePuisRelu() throws SQLException {
        Passage p = nouveauPassage("DUPONT", 0);
        assertTrue(p.getId() > 0);
        assertEquals(StatutPassage.ATTENTE_TRI, relire(p.getId()).getStatut());

        p.trier(NiveauTri.ORANGE, ioa);
        p.prendreEnCharge(medecin, T0.plusMinutes(8));
        p.cloturer(Ccmu.TROIS, Orientation.HOSPITALISATION, T0.plusMinutes(95));
        bdd.transaction(c -> {
            passages.mettreAJour(c, p);
            return null;
        });

        Passage relu = relire(p.getId());
        assertEquals("DUPONT", relu.getPatient().getNom());
        assertEquals("douleur abdominale", relu.getMotif());
        assertEquals(T0, relu.getDateArrivee());
        assertEquals(StatutPassage.TERMINE, relu.getStatut());
        assertEquals(NiveauTri.ORANGE, relu.getNiveauTri());
        assertEquals(T0.plusMinutes(10), relu.getEcheance());
        assertEquals(Long.valueOf(ioa.getId()), relu.getInfirmierId());
        assertEquals(Long.valueOf(medecin.getId()), relu.getMedecinId());
        assertEquals(T0.plusMinutes(8), relu.getDatePriseEnCharge());
        assertEquals(Ccmu.TROIS, relu.getCcmu());
        assertEquals(Orientation.HOSPITALISATION, relu.getOrientation());
        assertEquals(T0.plusMinutes(95), relu.getDateSortie());
    }

    @Test
    void lesDatesSontEcritesAvecLesSecondes() throws SQLException {
        Passage p = nouveauPassage("DUPONT", 0);   // arrivée à 08:00 pile
        String brut = bdd.lire(c -> {
            try (Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery("SELECT date_arrivee FROM passage WHERE id = " + p.getId())) {
                return rs.getString(1);
            }
        });
        assertEquals("2026-11-15T08:00:00", brut);
    }

    @Test
    void laBaseRefuseUnEtatIncoherent() throws SQLException {
        Passage p = nouveauPassage("DUPONT", 0);
        // statut EN_ATTENTE sans niveau de tri : interdit par une contrainte CHECK
        Passage incoherent = Passage.reconstituer(p.getId(), p.getPatient(), p.getMotif(), p.getDateArrivee(),
                StatutPassage.EN_ATTENTE, null, null, null, null, null, null, null, null);
        assertThrows(SQLException.class, () -> bdd.transaction(c -> {
            passages.mettreAJour(c, incoherent);
            return null;
        }));
    }

    @Test
    void unPatientNonEnregistreEstRefuse() {
        Passage p = new Passage(0, new Patient(0, "X", "Y", null, null, null), "motif", T0);
        assertThrows(IllegalArgumentException.class, () -> bdd.transaction(c -> passages.inserer(c, p)));
    }

    @Test
    void laFileDeTriageSeReconstruitDepuisLaBase() throws SQLException {
        Passage vert = nouveauPassage("VERT", 0);
        Passage orange = nouveauPassage("ORANGE", 5);
        Passage nonTrie = nouveauPassage("NONTRIE", 6);
        Passage jaune = nouveauPassage("JAUNE", 10);
        vert.trier(NiveauTri.VERT, ioa);
        orange.trier(NiveauTri.ORANGE, ioa);
        jaune.trier(NiveauTri.JAUNE, ioa);
        bdd.transaction(c -> {
            passages.mettreAJour(c, vert);
            passages.mettreAJour(c, orange);
            passages.mettreAJour(c, jaune);
            return null;
        });

        // Ce que fera ServiceTriage.recharger() au démarrage du serveur
        FileTriage file = new FileTriage();
        for (Passage p : bdd.lire(c -> passages.trouverParStatut(c, StatutPassage.EN_ATTENTE))) {
            file.ajouter(p);
        }

        List<String> ordre = new ArrayList<>();
        while (!file.estVide()) {
            ordre.add(file.extraire().getPatient().getNom());
        }
        assertEquals(List.of("ORANGE", "JAUNE", "VERT"), ordre);
        assertEquals(1, bdd.lire(c -> passages.trouverParStatut(c, StatutPassage.ATTENTE_TRI)).size());
        assertEquals(nonTrie.getId(),
                bdd.lire(c -> passages.trouverParStatut(c, StatutPassage.ATTENTE_TRI)).get(0).getId());
    }

    @Test
    void lesArriveesSontFiltreesParPeriode() throws SQLException {
        nouveauPassage("A", 0);
        nouveauPassage("B", 59);
        nouveauPassage("C", 60);
        assertEquals(2, bdd.lire(c -> passages.trouverArrivesEntre(c, T0, T0.plusHours(1))).size());
    }
}
