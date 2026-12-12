package com.urgences;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Vérifie que l'environnement est prêt : Java, le pilote SQLite,
 * le fichier schema.sql et les contraintes principales de la base.
 */
class InstallationTest {

    /** Ouvre une base SQLite en mémoire et y exécute schema.sql. */
    private Connection baseDeTest() throws SQLException, IOException {
        Connection c = DriverManager.getConnection("jdbc:sqlite::memory:");
        try (InputStream in = getClass().getResourceAsStream("/db/schema.sql")) {
            assertNotNull(in, "schema.sql introuvable dans src/main/resources/db");
            String script = new String(in.readAllBytes(), StandardCharsets.UTF_8)
                    .replaceAll("(?m)--.*$", "");      // retire les commentaires
            try (Statement st = c.createStatement()) {
                for (String instruction : script.split(";")) {
                    if (!instruction.isBlank()) {
                        st.execute(instruction);
                    }
                }
            }
        }
        return c;
    }

    @Test
    void leSchemaCreeLesSixBoxes() throws Exception {
        try (Connection c = baseDeTest();
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM box WHERE libre = 1")) {
            assertEquals(6, rs.getInt(1));
        }
    }

    @Test
    void unBoxNePeutPasEtreAttribueDeuxFois() throws Exception {
        try (Connection c = baseDeTest(); Statement st = c.createStatement()) {
            st.execute("INSERT INTO patient(nom, prenom) VALUES ('DUPONT', 'Marie')");
            st.execute("INSERT INTO passage(patient_id, motif, date_arrivee) "
                     + "VALUES (1, 'douleur', '2026-11-15T17:00:00')");
            String affecter = "UPDATE box SET passage_id = 1, libre = 0 "
                            + "WHERE id = 1 AND libre = 1";
            assertEquals(1, st.executeUpdate(affecter), "première affectation");
            assertEquals(0, st.executeUpdate(affecter), "le box est déjà pris");
        }
    }

    @Test
    void lesClesEtrangeresSontVerifiees() throws Exception {
        try (Connection c = baseDeTest(); Statement st = c.createStatement()) {
            assertThrows(SQLException.class, () -> st.execute(
                    "INSERT INTO passage(patient_id, motif, date_arrivee) "
                  + "VALUES (999, 'x', '2026-11-15T17:00:00')"));
        }
    }
}
