package com.urgences.dao;

import com.urgences.modele.EntreeJournal;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static com.urgences.dao.ConversionSql.*;

/**
 * Journal des actions, en écriture seule.
 * À appeler dans la MÊME transaction que l'action journalisée :
 * si l'action est annulée, sa ligne de journal l'est aussi.
 */
public class JournalDao implements Dao<EntreeJournal> {

    private static final String SELECT =
            "SELECT id, date_action, utilisateur_id, action, details FROM journal";

    /** Raccourci pour journaliser une action. */
    public void ecrire(Connection c, Long utilisateurId, String action, String details) throws SQLException {
        inserer(c, new EntreeJournal(0, LocalDateTime.now(), utilisateurId, action, details));
    }

    @Override
    public long inserer(Connection c, EntreeJournal e) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO journal(date_action, utilisateur_id, action, details) VALUES (?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, texte(e.date()));
            longOuNull(ps, 2, e.utilisateurId());
            ps.setString(3, e.action());
            ps.setString(4, e.details());
            ps.executeUpdate();
            return idGenere(ps);
        }
    }

    /** Les {@code n} entrées les plus récentes, la plus récente en premier. */
    public List<EntreeJournal> dernieres(Connection c, int n) throws SQLException {
        return liste(c, SELECT + " ORDER BY id DESC LIMIT ?", n);
    }

    /** Date de la dernière connexion réussie d'un utilisateur, ou null. */
    public LocalDateTime derniereConnexion(Connection c, long utilisateurId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT MAX(date_action) FROM journal WHERE action = 'CONNEXION' AND utilisateur_id = ?")) {
            ps.setLong(1, utilisateurId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? dateHeure(rs.getString(1)) : null;
            }
        }
    }

    @Override
    public Optional<EntreeJournal> trouverParId(Connection c, long id) throws SQLException {
        List<EntreeJournal> l = liste(c, SELECT + " WHERE id = ?", id);
        return l.isEmpty() ? Optional.empty() : Optional.of(l.get(0));
    }

    @Override
    public List<EntreeJournal> trouverTous(Connection c) throws SQLException {
        return liste(c, SELECT + " ORDER BY id", null);
    }

    @Override
    public void mettreAJour(Connection c, EntreeJournal e) {
        throw new UnsupportedOperationException("Le journal est en écriture seule");
    }

    private List<EntreeJournal> liste(Connection c, String sql, Number parametre) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            if (parametre != null) {
                ps.setLong(1, parametre.longValue());
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<EntreeJournal> resultat = new ArrayList<>();
                while (rs.next()) {
                    resultat.add(new EntreeJournal(rs.getLong("id"), dateHeure(rs.getString("date_action")),
                            longOuNull(rs, "utilisateur_id"), rs.getString("action"), rs.getString("details")));
                }
                return resultat;
            }
        }
    }
}
