package com.urgences.dao;

import com.urgences.modele.Constantes;
import com.urgences.modele.EvaluationTri;
import com.urgences.modele.NiveauTri;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static com.urgences.dao.ConversionSql.*;

/** Historique des tris, avec les constantes. Une évaluation n'est jamais modifiée : on en ajoute une nouvelle. */
public class EvaluationTriDao implements Dao<EvaluationTri> {

    private static final String CONSTANTES = "ta_systolique, ta_diastolique, frequence_cardiaque, "
            + "frequence_respiratoire, saturation, temperature, douleur, glasgow, glycemie";
    private static final String SELECT = "SELECT id, passage_id, infirmier_id, niveau_tri, date_eval, commentaire, "
            + CONSTANTES + " FROM evaluation_tri";

    @Override
    public Optional<EvaluationTri> trouverParId(Connection c, long id) throws SQLException {
        List<EvaluationTri> l = liste(c, SELECT + " WHERE id = ?", id);
        return l.isEmpty() ? Optional.empty() : Optional.of(l.get(0));
    }

    @Override
    public List<EvaluationTri> trouverTous(Connection c) throws SQLException {
        return liste(c, SELECT + " ORDER BY id", null);
    }

    /** Toutes les évaluations d'un passage, de la plus ancienne à la plus récente. */
    public List<EvaluationTri> historique(Connection c, long passageId) throws SQLException {
        return liste(c, SELECT + " WHERE passage_id = ? ORDER BY id", passageId);
    }

    @Override
    public long inserer(Connection c, EvaluationTri e) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO evaluation_tri(passage_id, infirmier_id, niveau_tri, date_eval, commentaire, "
                + CONSTANTES + ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, e.passageId());
            ps.setLong(2, e.infirmierId());
            ps.setInt(3, e.niveau().getNiveau());
            ps.setString(4, texte(e.date()));
            ps.setString(5, e.commentaire());
            Constantes k = e.constantes();
            entier(ps, 6, k.taSystolique());
            entier(ps, 7, k.taDiastolique());
            entier(ps, 8, k.frequenceCardiaque());
            entier(ps, 9, k.frequenceRespiratoire());
            entier(ps, 10, k.saturation());
            decimal(ps, 11, k.temperature());
            entier(ps, 12, k.douleur());
            entier(ps, 13, k.glasgow());
            decimal(ps, 14, k.glycemie());
            ps.executeUpdate();
            return idGenere(ps);
        }
    }

    @Override
    public void mettreAJour(Connection c, EvaluationTri e) {
        throw new UnsupportedOperationException("L'historique du tri ne se modifie pas");
    }

    private static void entier(PreparedStatement ps, int i, Integer v) throws SQLException {
        if (v == null) {
            ps.setNull(i, Types.INTEGER);
        } else {
            ps.setInt(i, v);
        }
    }

    private static void decimal(PreparedStatement ps, int i, Double v) throws SQLException {
        if (v == null) {
            ps.setNull(i, Types.REAL);
        } else {
            ps.setDouble(i, v);
        }
    }

    private static Integer entier(ResultSet rs, String col) throws SQLException {
        int v = rs.getInt(col);
        return rs.wasNull() ? null : v;
    }

    private static Double decimal(ResultSet rs, String col) throws SQLException {
        double v = rs.getDouble(col);
        return rs.wasNull() ? null : v;
    }

    private List<EvaluationTri> liste(Connection c, String sql, Long parametre) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            if (parametre != null) {
                ps.setLong(1, parametre);
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<EvaluationTri> resultat = new ArrayList<>();
                while (rs.next()) {
                    Constantes k = new Constantes(entier(rs, "ta_systolique"), entier(rs, "ta_diastolique"),
                            entier(rs, "frequence_cardiaque"), entier(rs, "frequence_respiratoire"),
                            entier(rs, "saturation"), decimal(rs, "temperature"), entier(rs, "douleur"),
                            entier(rs, "glasgow"), decimal(rs, "glycemie"));
                    resultat.add(new EvaluationTri(rs.getLong("id"), rs.getLong("passage_id"),
                            rs.getLong("infirmier_id"), NiveauTri.depuisNiveau(rs.getInt("niveau_tri")),
                            dateHeure(rs.getString("date_eval")), rs.getString("commentaire"), k));
                }
                return resultat;
            }
        }
    }
}
