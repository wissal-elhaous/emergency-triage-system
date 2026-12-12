package com.urgences.dao;

import com.urgences.modele.Couverture;
import com.urgences.modele.Patient;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static com.urgences.dao.ConversionSql.*;

/**
 * Patients. La partie administrative et la partie médicale du dossier se mettent à jour
 * séparément : l'agent d'accueil ne peut pas écraser les antécédents, et inversement.
 */
public class PatientDao implements Dao<Patient> {

    static final String COLONNES = "id, nom, prenom, date_naissance, sexe, telephone, cin, adresse, "
            + "contact_nom, contact_telephone, couverture, numero_couverture, "
            + "groupe_sanguin, allergies, antecedents, traitements";

    @Override
    public Optional<Patient> trouverParId(Connection c, long id) throws SQLException {
        List<Patient> l = liste(c, "SELECT " + COLONNES + " FROM patient WHERE id = ?", id);
        return l.isEmpty() ? Optional.empty() : Optional.of(l.get(0));
    }

    public Optional<Patient> trouverParCin(Connection c, String cin) throws SQLException {
        List<Patient> l = liste(c, "SELECT " + COLONNES + " FROM patient WHERE cin = ?", cin.toUpperCase());
        return l.isEmpty() ? Optional.empty() : Optional.of(l.get(0));
    }

    @Override
    public List<Patient> trouverTous(Connection c) throws SQLException {
        return liste(c, "SELECT " + COLONNES + " FROM patient ORDER BY nom, prenom");
    }

    /** Recherche par début de nom, par CIN ou par téléphone (au plus 20 résultats). */
    public List<Patient> rechercher(Connection c, String texte) throws SQLException {
        String t = texte.strip();
        return liste(c, "SELECT " + COLONNES + " FROM patient "
                + "WHERE nom LIKE ? OR (nom || ' ' || prenom) LIKE ? OR cin = ? OR telephone = ? "
                + "ORDER BY nom, prenom LIMIT 20",
                t.toUpperCase() + "%", t.toUpperCase() + "%", t.toUpperCase(), t);
    }

    /** Ancienne recherche (par début de nom), conservée pour compatibilité. */
    public List<Patient> rechercherParNom(Connection c, String debutNom) throws SQLException {
        return liste(c, "SELECT " + COLONNES + " FROM patient WHERE nom LIKE ? ORDER BY nom, prenom",
                debutNom.strip().toUpperCase() + "%");
    }

    @Override
    public long inserer(Connection c, Patient p) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO patient(nom, prenom, date_naissance, sexe, telephone, cin, adresse, contact_nom, "
                + "contact_telephone, couverture, numero_couverture, groupe_sanguin, allergies, antecedents, "
                + "traitements) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, p.getNom());
            ps.setString(2, p.getPrenom());
            ps.setString(3, texte(p.getDateNaissance()));
            ps.setString(4, p.getSexe());
            remplirAdministratif(ps, 5, p);
            remplirMedical(ps, 12, p);
            ps.executeUpdate();
            long id = idGenere(ps);
            p.setId(id);
            return id;
        }
    }

    /** Met à jour l'identité et la partie administrative ET médicale. */
    @Override
    public void mettreAJour(Connection c, Patient p) throws SQLException {
        mettreAJourAdministratif(c, p);
        mettreAJourMedical(c, p);
    }

    /** Partie administrative seulement (agent d'accueil). */
    public void mettreAJourAdministratif(Connection c, Patient p) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE patient SET telephone = ?, cin = ?, adresse = ?, "
                + "contact_nom = ?, contact_telephone = ?, couverture = ?, numero_couverture = ? WHERE id = ?")) {
            remplirAdministratif(ps, 1, p);
            ps.setLong(8, p.getId());
            ps.executeUpdate();
        }
    }

    /** Partie médicale seulement (soignants). */
    public void mettreAJourMedical(Connection c, Patient p) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE patient SET groupe_sanguin = ?, allergies = ?, "
                + "antecedents = ?, traitements = ? WHERE id = ?")) {
            remplirMedical(ps, 1, p);
            ps.setLong(5, p.getId());
            ps.executeUpdate();
        }
    }

    private void remplirAdministratif(PreparedStatement ps, int i, Patient p) throws SQLException {
        ps.setString(i, p.getTelephone());
        ps.setString(i + 1, p.getCin());
        ps.setString(i + 2, p.getAdresse());
        ps.setString(i + 3, p.getContactNom());
        ps.setString(i + 4, p.getContactTelephone());
        ps.setString(i + 5, p.getCouverture() == null ? null : p.getCouverture().name());
        ps.setString(i + 6, p.getNumeroCouverture());
    }

    private void remplirMedical(PreparedStatement ps, int i, Patient p) throws SQLException {
        ps.setString(i, p.getGroupeSanguin());
        ps.setString(i + 1, p.getAllergies());
        ps.setString(i + 2, p.getAntecedents());
        ps.setString(i + 3, p.getTraitements());
    }

    private List<Patient> liste(Connection c, String sql, Object... parametres) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < parametres.length; i++) {
                ps.setObject(i + 1, parametres[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<Patient> resultat = new ArrayList<>();
                while (rs.next()) {
                    resultat.add(lire(rs, ""));
                }
                return resultat;
            }
        }
    }

    /**
     * Construit un patient à partir de la ligne courante.
     *
     * @param prefixe préfixe des colonnes (« pa_ » dans une jointure, « » sinon)
     */
    static Patient lire(ResultSet rs, String prefixe) throws SQLException {
        Patient p = new Patient(rs.getLong(prefixe + "id"), rs.getString(prefixe + "nom"),
                rs.getString(prefixe + "prenom"), date(rs.getString(prefixe + "date_naissance")),
                rs.getString(prefixe + "sexe"), rs.getString(prefixe + "telephone"));
        String couverture = rs.getString(prefixe + "couverture");
        p.renseignerAdministratif(rs.getString(prefixe + "cin"), rs.getString(prefixe + "telephone"),
                rs.getString(prefixe + "adresse"), rs.getString(prefixe + "contact_nom"),
                rs.getString(prefixe + "contact_telephone"),
                couverture == null ? null : Couverture.valueOf(couverture), rs.getString(prefixe + "numero_couverture"));
        p.renseignerMedical(rs.getString(prefixe + "groupe_sanguin"), rs.getString(prefixe + "allergies"),
                rs.getString(prefixe + "antecedents"), rs.getString(prefixe + "traitements"));
        return p;
    }
}
