package com.urgences.dao;

import com.urgences.modele.Filiere;
import com.urgences.modele.Role;
import com.urgences.modele.Utilisateur;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static com.urgences.dao.ConversionSql.idGenere;

public class UtilisateurDao implements Dao<Utilisateur> {

    private static final String SELECT =
            "SELECT id, login, hash_mdp, sel, nom, prenom, role, actif FROM utilisateur";

    @Override
    public Optional<Utilisateur> trouverParId(Connection c, long id) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SELECT + " WHERE id = ?")) {
            ps.setLong(1, id);
            return un(ps);
        }
    }

    public Optional<Utilisateur> trouverParLogin(Connection c, String login) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SELECT + " WHERE login = ?")) {
            ps.setString(1, login);
            return un(ps);
        }
    }

    public boolean existeAvecRole(Connection c, Role role) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT 1 FROM utilisateur WHERE role = ? LIMIT 1")) {
            ps.setString(1, role.name());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    @Override
    public List<Utilisateur> trouverTous(Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SELECT + " ORDER BY role, nom, prenom");
             ResultSet rs = ps.executeQuery()) {
            List<Utilisateur> resultat = new ArrayList<>();
            while (rs.next()) {
                resultat.add(lire(rs));
            }
            return resultat;
        }
    }

    /** @throws SQLException si le login existe déjà (contrainte UNIQUE) */
    @Override
    public long inserer(Connection c, Utilisateur u) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO utilisateur(login, hash_mdp, sel, nom, prenom, role, actif) VALUES (?, ?, ?, ?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, u.getLogin());
            ps.setString(2, u.getHashMdp());
            ps.setString(3, u.getSel());
            ps.setString(4, u.getNom());
            ps.setString(5, u.getPrenom());
            ps.setString(6, u.getRole().name());
            ps.setInt(7, u.isActif() ? 1 : 0);
            ps.executeUpdate();
            long id = idGenere(ps);
            u.setId(id);
            return id;
        }
    }

    /** Met à jour le mot de passe et l'état actif (le login, le nom et le rôle ne changent pas). */
    @Override
    public void mettreAJour(Connection c, Utilisateur u) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE utilisateur SET hash_mdp = ?, sel = ?, actif = ? WHERE id = ?")) {
            ps.setString(1, u.getHashMdp());
            ps.setString(2, u.getSel());
            ps.setInt(3, u.isActif() ? 1 : 0);
            ps.setLong(4, u.getId());
            ps.executeUpdate();
        }
    }

    private Optional<Utilisateur> un(PreparedStatement ps) throws SQLException {
        try (ResultSet rs = ps.executeQuery()) {
            return rs.next() ? Optional.of(lire(rs)) : Optional.empty();
        }
    }

    private Utilisateur lire(ResultSet rs) throws SQLException {
        return Utilisateur.creer(Role.valueOf(rs.getString("role")),
                rs.getLong("id"), rs.getString("login"), rs.getString("hash_mdp"), rs.getString("sel"),
                rs.getString("nom"), rs.getString("prenom"), rs.getInt("actif") == 1);
    }

    /** Filières d'un médecin ; vide = médecin polyvalent. */
    public Set<Filiere> filieres(Connection c, long utilisateurId) throws SQLException {
        Set<Filiere> resultat = EnumSet.noneOf(Filiere.class);
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT filiere FROM medecin_filiere WHERE utilisateur_id = ?")) {
            ps.setLong(1, utilisateurId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    resultat.add(Filiere.valueOf(rs.getString(1)));
                }
            }
        }
        return resultat;
    }

    /** Remplace les filières d'un médecin. */
    public void definirFilieres(Connection c, long utilisateurId, Set<Filiere> filieres)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("DELETE FROM medecin_filiere WHERE utilisateur_id = ?")) {
            ps.setLong(1, utilisateurId);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO medecin_filiere(utilisateur_id, filiere) VALUES (?, ?)")) {
            for (Filiere f : filieres) {
                ps.setLong(1, utilisateurId);
                ps.setString(2, f.name());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }
}
