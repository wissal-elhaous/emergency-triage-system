package com.urgences.dao;

import com.urgences.modele.Box;
import com.urgences.modele.Filiere;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static com.urgences.dao.ConversionSql.*;

public class BoxDao implements Dao<Box> {

    private static final String SELECT = "SELECT id, nom, passage_id, filiere FROM box";

    @Override
    public Optional<Box> trouverParId(Connection c, long id) throws SQLException {
        return un(c, SELECT + " WHERE id = ?", id);
    }

    /** Le box occupé par un passage, s'il y en a un. */
    public Optional<Box> trouverParPassage(Connection c, long passageId) throws SQLException {
        return un(c, SELECT + " WHERE passage_id = ?", passageId);
    }

    @Override
    public List<Box> trouverTous(Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SELECT + " ORDER BY id");
             ResultSet rs = ps.executeQuery()) {
            List<Box> resultat = new ArrayList<>();
            while (rs.next()) {
                resultat.add(lire(rs));
            }
            return resultat;
        }
    }

    /**
     * Le box libre à donner à un patient de cette filière : d'abord un box réservé à sa filière,
     * puis un box partagé. Un patient de niveau 1 (urgence vitale) peut prendre en dernier recours
     * un box réservé à une autre filière.
     */
    public Optional<Box> premierLibrePour(Connection c, Filiere filiere, boolean urgenceVitale) throws SQLException {
        String code = filiere == null ? "" : filiere.name();
        String sql = SELECT + " WHERE libre = 1"
                + (urgenceVitale ? "" : " AND (filiere IS NULL OR filiere = ?)")
                + " ORDER BY CASE WHEN filiere = ? THEN 0 WHEN filiere IS NULL THEN 1 ELSE 2 END, id LIMIT 1";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            int i = 1;
            if (!urgenceVitale) {
                ps.setString(i++, code);
            }
            ps.setString(i, code);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(lire(rs)) : Optional.empty();
            }
        }
    }

    /** Réserve un box à une filière, ou le rend partagé ({@code null}). */
    public void reserver(Connection c, long boxId, Filiere filiere) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE box SET filiere = ? WHERE id = ?")) {
            ps.setString(1, filiere == null ? null : filiere.name());
            ps.setLong(2, boxId);
            if (ps.executeUpdate() != 1) {
                throw new SQLException("Box introuvable : " + boxId);
            }
        }
    }

    public Optional<Box> premierLibre(Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SELECT + " WHERE libre = 1 ORDER BY id LIMIT 1");
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? Optional.of(lire(rs)) : Optional.empty();
        }
    }

    /**
     * Occupe le box SEULEMENT s'il est encore libre, en une seule instruction.
     * Si deux médecins tentent d'occuper le même box, un seul UPDATE modifie la ligne :
     * l'autre obtient 0 et doit essayer un autre box.
     *
     * @return vrai si le box a été attribué, faux s'il était déjà pris
     */
    public boolean affecterSiLibre(Connection c, long boxId, long passageId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE box SET passage_id = ?, libre = 0 WHERE id = ? AND libre = 1")) {
            ps.setLong(1, passageId);
            ps.setLong(2, boxId);
            return ps.executeUpdate() == 1;
        }
    }

    public void liberer(Connection c, long boxId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE box SET passage_id = NULL, libre = 1 WHERE id = ?")) {
            ps.setLong(1, boxId);
            ps.executeUpdate();
        }
    }

    @Override
    public long inserer(Connection c, Box b) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO box(nom) VALUES (?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, b.getNom());
            ps.executeUpdate();
            return idGenere(ps);
        }
    }

    @Override
    public void mettreAJour(Connection c, Box b) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE box SET nom = ?, passage_id = ?, libre = ? WHERE id = ?")) {
            ps.setString(1, b.getNom());
            longOuNull(ps, 2, b.getPassageId());
            ps.setInt(3, b.isLibre() ? 1 : 0);
            ps.setLong(4, b.getId());
            ps.executeUpdate();
        }
    }

    private Optional<Box> un(Connection c, String sql, long parametre) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, parametre);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(lire(rs)) : Optional.empty();
            }
        }
    }

    private Box lire(ResultSet rs) throws SQLException {
        String filiere = rs.getString("filiere");
        return new Box(rs.getLong("id"), rs.getString("nom"), longOuNull(rs, "passage_id"),
                filiere == null ? null : Filiere.valueOf(filiere));
    }
}
