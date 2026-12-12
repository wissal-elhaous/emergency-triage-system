package com.urgences.dao;

import com.urgences.modele.Ccmu;
import com.urgences.modele.Filiere;
import com.urgences.modele.ModeArrivee;
import com.urgences.modele.NiveauTri;
import com.urgences.modele.Orientation;
import com.urgences.modele.Passage;
import com.urgences.modele.StatutPassage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static com.urgences.dao.ConversionSql.*;

/**
 * Accès aux passages. Chaque lecture joint le patient (une seule requête au lieu de n+1).
 * Le patient doit déjà être enregistré avant l'insertion du passage.
 */
public class PassageDao implements Dao<Passage> {

    private static final String SELECT = """
            SELECT p.id, p.motif, p.date_arrivee, p.statut, p.niveau_tri, p.echeance,
                   p.infirmier_id, p.medecin_id, p.date_prise_en_charge,
                   p.ccmu, p.orientation, p.diagnostic, p.date_sortie, p.mode_arrivee, p.enregistre_par, p.filiere,
                   pa.id AS pa_id, pa.nom AS pa_nom, pa.prenom AS pa_prenom,
                   pa.date_naissance AS pa_date_naissance, pa.sexe AS pa_sexe, pa.telephone AS pa_telephone,
                   pa.cin AS pa_cin, pa.adresse AS pa_adresse, pa.contact_nom AS pa_contact_nom,
                   pa.contact_telephone AS pa_contact_telephone, pa.couverture AS pa_couverture,
                   pa.numero_couverture AS pa_numero_couverture, pa.groupe_sanguin AS pa_groupe_sanguin,
                   pa.allergies AS pa_allergies, pa.antecedents AS pa_antecedents,
                   pa.traitements AS pa_traitements
            FROM passage p
            JOIN patient pa ON pa.id = p.patient_id
            """;

    @Override
    public Optional<Passage> trouverParId(Connection c, long id) throws SQLException {
        List<Passage> l = liste(c, SELECT + " WHERE p.id = ?", ps -> ps.setLong(1, id));
        return l.isEmpty() ? Optional.empty() : Optional.of(l.get(0));
    }

    @Override
    public List<Passage> trouverTous(Connection c) throws SQLException {
        return liste(c, SELECT + " ORDER BY p.id", ps -> { });
    }

    /** Passages d'un statut donné, dans l'ordre d'arrivée. */
    public List<Passage> trouverParStatut(Connection c, StatutPassage statut) throws SQLException {
        return liste(c, SELECT + " WHERE p.statut = ? ORDER BY p.id", ps -> ps.setString(1, statut.name()));
    }

    /** Historique des venues d'un patient, la plus récente en premier. */
    public List<Passage> trouverParPatient(Connection c, long patientId) throws SQLException {
        return liste(c, SELECT + " WHERE p.patient_id = ? ORDER BY p.id DESC", ps -> ps.setLong(1, patientId));
    }

    /** Passages arrivés dans un intervalle [debut, fin[ (pour les statistiques). */
    public List<Passage> trouverArrivesEntre(Connection c, LocalDateTime debut,
                                             LocalDateTime fin) throws SQLException {
        return liste(c, SELECT + " WHERE p.date_arrivee >= ? AND p.date_arrivee < ? ORDER BY p.id", ps -> {
            ps.setString(1, texte(debut));
            ps.setString(2, texte(fin));
        });
    }

    @Override
    public long inserer(Connection c, Passage p) throws SQLException {
        if (p.getPatient().getId() == 0) {
            throw new IllegalArgumentException("Le patient doit être enregistré avant le passage");
        }
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO passage(patient_id, motif, date_arrivee, mode_arrivee, enregistre_par,
                                    statut, niveau_tri, echeance,
                                    infirmier_id, medecin_id, date_prise_en_charge,
                                    ccmu, orientation, date_sortie, diagnostic, filiere)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, p.getPatient().getId());
            ps.setString(2, p.getMotif());
            ps.setString(3, texte(p.getDateArrivee()));
            ps.setString(4, p.getModeArrivee() == null ? null : p.getModeArrivee().name());
            longOuNull(ps, 5, p.getEnregistrePar());
            remplirEtat(ps, 6, p);
            ps.executeUpdate();
            long id = idGenere(ps);
            p.setId(id);
            return id;
        }
    }

    /** Enregistre l'état courant du passage (statut, tri, prise en charge, clôture). */
    @Override
    public void mettreAJour(Connection c, Passage p) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                UPDATE passage SET statut = ?, niveau_tri = ?, echeance = ?,
                                   infirmier_id = ?, medecin_id = ?, date_prise_en_charge = ?,
                                   ccmu = ?, orientation = ?, date_sortie = ?, diagnostic = ?, filiere = ?
                WHERE id = ?""")) {
            remplirEtat(ps, 1, p);
            ps.setLong(12, p.getId());
            if (ps.executeUpdate() != 1) {
                throw new SQLException("Passage introuvable : " + p.getId());
            }
        }
    }

    /** Remplit les 11 colonnes d'état à partir de l'index donné. */
    private void remplirEtat(PreparedStatement ps, int i, Passage p) throws SQLException {
        ps.setString(i, p.getStatut().name());
        if (p.getNiveauTri() == null) {
            ps.setNull(i + 1, Types.INTEGER);
        } else {
            ps.setInt(i + 1, p.getNiveauTri().getNiveau());
        }
        ps.setString(i + 2, texte(p.getEcheance()));
        longOuNull(ps, i + 3, p.getInfirmierId());
        longOuNull(ps, i + 4, p.getMedecinId());
        ps.setString(i + 5, texte(p.getDatePriseEnCharge()));
        ps.setString(i + 6, p.getCcmu() == null ? null : p.getCcmu().getCode());
        ps.setString(i + 7, p.getOrientation() == null ? null : p.getOrientation().name());
        ps.setString(i + 8, texte(p.getDateSortie()));
        ps.setString(i + 9, p.getDiagnostic());
        ps.setString(i + 10, p.getFiliere() == null ? null : p.getFiliere().name());
    }

    // ------------------------------------------------------------------

    @FunctionalInterface
    private interface Parametres {
        void appliquer(PreparedStatement ps) throws SQLException;
    }

    private List<Passage> liste(Connection c, String sql, Parametres parametres) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            parametres.appliquer(ps);
            try (ResultSet rs = ps.executeQuery()) {
                List<Passage> resultat = new ArrayList<>();
                while (rs.next()) {
                    resultat.add(lire(rs));
                }
                return resultat;
            }
        }
    }

    private Passage lire(ResultSet rs) throws SQLException {
        int niveau = rs.getInt("niveau_tri");
        NiveauTri niveauTri = rs.wasNull() ? null : NiveauTri.depuisNiveau(niveau);
        String ccmu = rs.getString("ccmu");
        String orientation = rs.getString("orientation");
        String mode = rs.getString("mode_arrivee");
        Passage p = Passage.reconstituer(
                rs.getLong("id"),
                PatientDao.lire(rs, "pa_"),
                rs.getString("motif"),
                dateHeure(rs.getString("date_arrivee")),
                StatutPassage.valueOf(rs.getString("statut")),
                niveauTri,
                dateHeure(rs.getString("echeance")),
                longOuNull(rs, "infirmier_id"),
                longOuNull(rs, "medecin_id"),
                dateHeure(rs.getString("date_prise_en_charge")),
                ccmu == null ? null : Ccmu.depuisCode(ccmu),
                orientation == null ? null : Orientation.valueOf(orientation),
                dateHeure(rs.getString("date_sortie")));
        p.restaurerDiagnostic(rs.getString("diagnostic"));
        String filiere = rs.getString("filiere");
        p.restaurerFiliere(filiere == null ? null : Filiere.valueOf(filiere));
        p.renseignerAccueil(mode == null ? null : ModeArrivee.valueOf(mode), longOuNull(rs, "enregistre_par"));
        return p;
    }
}
