package com.urgences.dao;

import com.urgences.modele.Observation;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static com.urgences.dao.ConversionSql.*;

/** Observations médicales. Comme dans un vrai dossier, une note écrite n'est ni modifiée ni supprimée. */
public class ObservationDao implements Dao<Observation> {

    private static final String SELECT = "SELECT id, passage_id, medecin_id, date_obs, texte FROM observation";

    @Override
    public Optional<Observation> trouverParId(Connection c, long id) throws SQLException {
        List<Observation> l = liste(c, SELECT + " WHERE id = ?", id);
        return l.isEmpty() ? Optional.empty() : Optional.of(l.get(0));
    }

    @Override
    public List<Observation> trouverTous(Connection c) throws SQLException {
        return liste(c, SELECT + " ORDER BY id", null);
    }

    /** Observations d'un passage, de la plus ancienne à la plus récente. */
    public List<Observation> parPassage(Connection c, long passageId) throws SQLException {
        return liste(c, SELECT + " WHERE passage_id = ? ORDER BY id", passageId);
    }

    @Override
    public long inserer(Connection c, Observation o) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO observation(passage_id, medecin_id, date_obs, texte) VALUES (?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, o.passageId());
            ps.setLong(2, o.medecinId());
            ps.setString(3, texte(o.date()));
            ps.setString(4, o.texte());
            ps.executeUpdate();
            return idGenere(ps);
        }
    }

    @Override
    public void mettreAJour(Connection c, Observation o) {
        throw new UnsupportedOperationException("Une observation médicale ne se modifie pas : ajoutez-en une nouvelle");
    }

    private List<Observation> liste(Connection c, String sql, Long parametre) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            if (parametre != null) {
                ps.setLong(1, parametre);
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<Observation> resultat = new ArrayList<>();
                while (rs.next()) {
                    resultat.add(new Observation(rs.getLong("id"), rs.getLong("passage_id"), rs.getLong("medecin_id"),
                            dateHeure(rs.getString("date_obs")), rs.getString("texte")));
                }
                return resultat;
            }
        }
    }
}
