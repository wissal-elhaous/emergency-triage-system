package com.urgences.dao;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/**
 * Opérations communes à tous les DAO.
 *
 * <p>Chaque méthode reçoit la {@link Connection} en paramètre au lieu de l'ouvrir
 * elle-même : un service peut ainsi enchaîner plusieurs DAO dans UNE seule transaction
 * (voir {@link BaseDeDonnees#transaction}).</p>
 */
public interface Dao<T> {

    Optional<T> trouverParId(Connection c, long id) throws SQLException;

    List<T> trouverTous(Connection c) throws SQLException;

    /** Insère l'entité et renvoie l'identifiant attribué par la base. */
    long inserer(Connection c, T entite) throws SQLException;

    void mettreAJour(Connection c, T entite) throws SQLException;
}
