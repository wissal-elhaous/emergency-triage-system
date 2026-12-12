package com.urgences.dao;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

class SchemaVersionTest {

    @TempDir
    Path dossier;

    @Test
    void uneBaseDUneVersionPrecedenteEstRefuseeAvecUnMessageClair() throws Exception {
        String fichier = dossier.resolve("ancienne.db").toString();
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + fichier); Statement st = c.createStatement()) {
            st.execute("CREATE TABLE utilisateur (id INTEGER PRIMARY KEY)");      // ancienne base, version 0
        }
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> new BaseDeDonnees(fichier).initialiserSchema());
        assertTrue(e.getMessage().contains("Supprimez ce fichier"), e.getMessage());
    }

    @Test
    void uneBaseNeuveEstCreeeEnVersionCourante() throws Exception {
        String fichier = dossier.resolve("neuve.db").toString();
        BaseDeDonnees bdd = new BaseDeDonnees(fichier);
        bdd.initialiserSchema();
        bdd.initialiserSchema();                              // deuxième démarrage : accepté
        int version = bdd.lire(c -> {
            try (Statement st = c.createStatement(); var rs = st.executeQuery("PRAGMA user_version")) {
                return rs.getInt(1);
            }
        });
        assertEquals(BaseDeDonnees.VERSION_SCHEMA, version);
    }

    @Test
    void uneBaseDeVersion2EstMigreeEtSesPatientsTriesVontEnMedecine() throws Exception {
        String fichier = dossier.resolve("v2.db").toString();
        // On reconstruit une base du schéma 2 : le script actuel, sans ce qui concerne les filières.
        String script = new String(BaseDeDonnees.class.getResourceAsStream("/db/schema.sql").readAllBytes(),
                java.nio.charset.StandardCharsets.UTF_8).replaceAll("(?m)--.*$", "");
        StringBuilder v2 = new StringBuilder();
        for (String instruction : script.split(";")) {
            if (instruction.contains("filiere (") || instruction.contains("INTO filiere")
                    || instruction.contains("medecin_filiere")) {
                continue;
            }
            StringBuilder lignes = new StringBuilder();
            for (String ligne : instruction.split("\n")) {
                if (!ligne.contains("filiere")) {
                    lignes.append(ligne).append('\n');
                }
            }
            v2.append(lignes.toString().replace("user_version = 4", "user_version = 2")).append(';');
        }
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + fichier); Statement st = c.createStatement()) {
            for (String instruction : v2.toString().split(";")) {
                if (!instruction.isBlank()) {
                    st.execute(instruction);
                }
            }
            st.execute("INSERT INTO utilisateur(login, hash_mdp, sel, nom, prenom, role) VALUES ('ioa','h','s','M','S','INFIRMIER')");
            st.execute("INSERT INTO patient(nom, prenom) VALUES ('ANCIEN', 'Patient')");
            st.execute("INSERT INTO passage(patient_id, motif, date_arrivee, statut, niveau_tri, echeance, infirmier_id)"
                    + " VALUES (1, 'Toux', '2026-11-15T08:00:00', 'EN_ATTENTE', 4, '2026-11-15T10:00:00', 1)");
        }

        new BaseDeDonnees(fichier).initialiserSchema();

        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + fichier); Statement st = c.createStatement()) {
            try (var rs = st.executeQuery("PRAGMA user_version")) {
                assertEquals(BaseDeDonnees.VERSION_SCHEMA, rs.getInt(1));
            }
            try (var rs = st.executeQuery("SELECT filiere FROM passage WHERE id = 1")) {
                assertEquals("MEDECINE", rs.getString(1), "les données existantes sont gardées");
            }
            try (var rs = st.executeQuery("SELECT COUNT(*) FROM filiere")) {
                assertEquals(4, rs.getInt(1));
            }
            try (var rs = st.executeQuery("SELECT COUNT(*) FROM box WHERE filiere IS NULL")) {
                assertEquals(6, rs.getInt(1), "les boxes existants restent partagés");
            }
        }
    }
}
