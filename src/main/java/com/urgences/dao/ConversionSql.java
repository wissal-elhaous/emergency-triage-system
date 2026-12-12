package com.urgences.dao;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Conversions entre les types Java et les colonnes SQLite.
 *
 * <p>Les dates sont écrites avec un format FIXE ({@code 2026-11-15T08:00:00}).
 * {@code LocalDateTime.toString()} ne convient pas : il omet les secondes quand elles
 * valent 0 ({@code 2026-11-15T08:00}), et la comparaison de textes en SQL
 * ({@code ORDER BY}, {@code BETWEEN}) donnerait alors des résultats faux.</p>
 */
public final class ConversionSql {

    public static final DateTimeFormatter FORMAT_DATE_HEURE =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    private ConversionSql() { }

    public static String texte(LocalDateTime d) {
        return d == null ? null : d.format(FORMAT_DATE_HEURE);
    }

    public static String texte(LocalDate d) {
        return d == null ? null : d.toString();
    }

    public static LocalDateTime dateHeure(String s) {
        return s == null ? null : LocalDateTime.parse(s, FORMAT_DATE_HEURE);
    }

    public static LocalDate date(String s) {
        return s == null ? null : LocalDate.parse(s);
    }

    /** Lit une colonne entière qui peut être NULL. */
    public static Long longOuNull(ResultSet rs, String colonne) throws SQLException {
        long v = rs.getLong(colonne);
        return rs.wasNull() ? null : v;
    }

    /** Écrit un entier qui peut être null. */
    public static void longOuNull(PreparedStatement ps, int index, Long valeur) throws SQLException {
        if (valeur == null) {
            ps.setNull(index, Types.INTEGER);
        } else {
            ps.setLong(index, valeur);
        }
    }

    /** Récupère l'identifiant généré par le dernier INSERT. */
    public static long idGenere(Statement st) throws SQLException {
        try (ResultSet cles = st.getGeneratedKeys()) {
            if (!cles.next()) {
                throw new SQLException("Aucun identifiant généré");
            }
            return cles.getLong(1);
        }
    }
}
