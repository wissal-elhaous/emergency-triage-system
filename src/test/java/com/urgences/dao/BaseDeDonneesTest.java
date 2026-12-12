package com.urgences.dao;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static com.urgences.Fabrique.nouvelleBase;
import static org.junit.jupiter.api.Assertions.*;

class BaseDeDonneesTest {

    @TempDir
    Path dossier;

    private BaseDeDonnees bdd;

    @BeforeEach
    void preparer() throws SQLException {
        bdd = nouvelleBase(dossier);
    }

    private long compter(String table) throws SQLException {
        return bdd.lire(c -> {
            try (Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + table)) {
                return rs.getLong(1);
            }
        });
    }

    private void insererPatient(Connection c) throws SQLException {
        try (Statement st = c.createStatement()) {
            st.execute("INSERT INTO patient(nom, prenom) VALUES ('DUPONT', 'Marie')");
        }
    }

    @Test
    void leSchemaPeutEtreInitialiseDeuxFois() throws SQLException {
        bdd.initialiserSchema();
        assertEquals(6, compter("box"));
    }

    @Test
    void lesClesEtrangeresSontActiveesSurChaqueConnexion() throws SQLException {
        try (Connection c = bdd.ouvrirConnexion(); Statement st = c.createStatement()) {
            assertThrows(SQLException.class, () -> st.execute(
                    "INSERT INTO passage(patient_id, motif, date_arrivee) VALUES (999, 'x', 'x')"));
        }
    }

    @Test
    void leModeWalEstActif() throws SQLException {
        String mode = bdd.lire(c -> {
            try (Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery("PRAGMA journal_mode")) {
                return rs.getString(1);
            }
        });
        assertEquals("wal", mode);
    }

    @Test
    void uneTransactionReussieEstValidee() throws SQLException {
        bdd.transaction(c -> {
            insererPatient(c);
            return null;
        });
        assertEquals(1, compter("patient"));
    }

    @Test
    void uneTransactionEnErreurEstEntierementAnnulee() throws SQLException {
        assertThrows(IllegalStateException.class, () -> bdd.transaction(c -> {
            insererPatient(c);
            insererPatient(c);
            throw new IllegalStateException("panne au milieu de la transaction");
        }));
        assertEquals(0, compter("patient"));
    }
}
