package com.urgences.dao;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;

/**
 * Point d'accès unique à la base SQLite.
 *
 * <p>Chaque connexion est configurée de la même façon :</p>
 * <ul>
 *   <li>{@code foreign_keys} activé (SQLite le désactive par défaut) ;</li>
 *   <li>mode WAL : les lectures ne sont pas bloquées par une écriture ;</li>
 *   <li>{@code busy_timeout} : si la base est occupée, on attend jusqu'à 5 s au lieu d'échouer ;</li>
 *   <li>transactions IMMEDIATE : le verrou d'écriture est pris dès le début de la transaction,
 *       ce qui évite les interblocages entre deux transactions qui lisent puis écrivent.</li>
 * </ul>
 */
public class BaseDeDonnees {

    private final String url;
    private final Properties configuration = new Properties();

    /** @param cheminFichier chemin du fichier SQLite (créé s'il n'existe pas) */
    public BaseDeDonnees(String cheminFichier) {
        this.url = "jdbc:sqlite:" + cheminFichier;
        configuration.setProperty("foreign_keys", "true");
        configuration.setProperty("journal_mode", "WAL");
        configuration.setProperty("busy_timeout", "5000");
        configuration.setProperty("transaction_mode", "IMMEDIATE");
    }

    /** Ouvre une connexion configurée. L'appelant doit la fermer (try-with-resources). */
    public Connection ouvrirConnexion() throws SQLException {
        return DriverManager.getConnection(url, configuration);
    }

    /**
     * Exécute un travail dans une transaction : tout est validé (commit),
     * ou tout est annulé (rollback) si une exception survient.
     */
    public <T> T transaction(Travail<T> travail) throws SQLException {
        try (Connection c = ouvrirConnexion()) {
            c.setAutoCommit(false);
            try {
                T resultat = travail.executer(c);
                c.commit();
                return resultat;
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        }
    }

    /** Exécute une lecture simple, sans transaction explicite. */
    public <T> T lire(Travail<T> travail) throws SQLException {
        try (Connection c = ouvrirConnexion()) {
            return travail.executer(c);
        }
    }

    /**
     * Crée les tables à partir de {@code /db/schema.sql}.
     * Sans effet si elles existent déjà (CREATE ... IF NOT EXISTS).
     */
    public void initialiserSchema() throws SQLException {
        String script;
        try (InputStream in = BaseDeDonnees.class.getResourceAsStream("/db/schema.sql")) {
            if (in == null) {
                throw new IllegalStateException("Ressource /db/schema.sql introuvable");
            }
            script = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        script = script.replaceAll("(?m)--.*$", "");   // retire les commentaires SQL

        try (Connection c = ouvrirConnexion(); Statement st = c.createStatement()) {
            int version = verifierVersion(st);          // 0 : base neuve
            if (version == 2) {
                // Schéma 2 -> 3 : filière du patient. Les tables nouvelles sont créées par le script.
                st.execute("ALTER TABLE passage ADD COLUMN filiere TEXT REFERENCES filiere(code)");
            }
            if (version == 2 || version == 3) {
                // Schéma 3 -> 4 : boxes réservés à une filière (NULL = partagé).
                st.execute("ALTER TABLE box ADD COLUMN filiere TEXT REFERENCES filiere(code)");
            }
            for (String instruction : script.split(";")) {
                if (!instruction.isBlank()) {
                    st.execute(instruction);
                }
            }
            if (version == 2) {
                // Les patients déjà triés avant l'ajout des filières vont en médecine.
                st.execute("UPDATE passage SET filiere = 'MEDECINE' WHERE statut <> 'ATTENTE_TRI' AND filiere IS NULL");
            }
        }
    }

    /** Version du schéma attendue par ce code (PRAGMA user_version). */
    public static final int VERSION_SCHEMA = 4;

    /**
     * Refuse une base créée par une version plus ancienne de l'application : il lui manquerait
     * des colonnes, et l'erreur surviendrait plus tard, en plein service, de façon obscure.
     */
    private int verifierVersion(Statement st) throws SQLException {
        boolean existe;
        try (var rs = st.executeQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'utilisateur'")) {
            existe = rs.next();
        }
        if (!existe) {
            return 0;                                 // base neuve : le script la crée
        }
        int version;
        try (var rs = st.executeQuery("PRAGMA user_version")) {
            version = rs.getInt(1);
        }
        if (version >= 2) {
            return version;                           // migrable automatiquement (filières, boxes)
        }
        if (version < VERSION_SCHEMA) {
            throw new IllegalStateException("La base " + url.substring("jdbc:sqlite:".length())
                    + " a été créée par une version précédente de l'application (schéma " + version
                    + ", attendu " + VERSION_SCHEMA + "). Supprimez ce fichier (ainsi que ses fichiers"
                    + " -wal et -shm) pour en créer une nouvelle.");
        }
        return version;
    }
}
