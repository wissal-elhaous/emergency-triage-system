package com.urgences.dao;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Un travail à exécuter avec une connexion, typiquement dans une transaction.
 * Interface fonctionnelle : on l'écrit sous forme de lambda.
 */
@FunctionalInterface
public interface Travail<T> {
    T executer(Connection c) throws SQLException;
}
