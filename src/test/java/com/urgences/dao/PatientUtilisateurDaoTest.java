package com.urgences.dao;

import com.urgences.modele.Medecin;
import com.urgences.modele.Patient;
import com.urgences.modele.Role;
import com.urgences.modele.Utilisateur;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

import static com.urgences.Fabrique.nouvelleBase;
import static org.junit.jupiter.api.Assertions.*;

class PatientUtilisateurDaoTest {

    @TempDir
    Path dossier;

    private BaseDeDonnees bdd;
    private final PatientDao patients = new PatientDao();
    private final UtilisateurDao utilisateurs = new UtilisateurDao();

    @BeforeEach
    void preparer() throws SQLException {
        bdd = nouvelleBase(dossier);
    }

    @Test
    void unPatientEstEnregistrePuisRelu() throws SQLException {
        Patient p = new Patient(0, "Dupont", "Marie", LocalDate.of(1985, 3, 12), "F", "0612345678");
        long id = bdd.transaction(c -> patients.inserer(c, p));
        assertTrue(id > 0);
        assertEquals(id, p.getId());

        Patient relu = bdd.lire(c -> patients.trouverParId(c, id)).orElseThrow();
        assertEquals("DUPONT", relu.getNom());
        assertEquals("Marie", relu.getPrenom());
        assertEquals(LocalDate.of(1985, 3, 12), relu.getDateNaissance());
        assertEquals("F", relu.getSexe());
    }

    @Test
    void laRechercheParNomIgnoreLaCasse() throws SQLException {
        bdd.transaction(c -> {
            patients.inserer(c, new Patient(0, "Dupont", "Marie", null, null, null));
            patients.inserer(c, new Patient(0, "Durand", "Paul", null, null, null));
            return null;
        });
        List<Patient> trouves = bdd.lire(c -> patients.rechercherParNom(c, "dup"));
        assertEquals(1, trouves.size());
        assertEquals("DUPONT", trouves.get(0).getNom());
    }

    @Test
    void unUtilisateurEstReluAvecLaBonneSousClasse() throws SQLException {
        bdd.transaction(c -> utilisateurs.inserer(c,
                new Medecin(0, "kbenali", "hash", "sel", "BENALI", "Karim", true)));

        Utilisateur relu = bdd.lire(c -> utilisateurs.trouverParLogin(c, "kbenali")).orElseThrow();
        assertTrue(relu instanceof Medecin);
        assertEquals(Role.MEDECIN, relu.getRole());
        assertTrue(bdd.lire(c -> utilisateurs.existeAvecRole(c, Role.MEDECIN)));
        assertFalse(bdd.lire(c -> utilisateurs.existeAvecRole(c, Role.ADMIN)));
    }

    @Test
    void unLoginEnDoubleEstRefuse() throws SQLException {
        bdd.transaction(c -> utilisateurs.inserer(c,
                new Medecin(0, "kbenali", "h", "s", "BENALI", "Karim", true)));
        assertThrows(SQLException.class, () -> bdd.transaction(c -> utilisateurs.inserer(c,
                new Medecin(0, "kbenali", "h", "s", "AUTRE", "Nom", true))));
    }

    @Test
    void unLoginInconnuNeRenvoieRien() throws SQLException {
        assertTrue(bdd.lire(c -> utilisateurs.trouverParLogin(c, "personne")).isEmpty());
    }
}
